package me.rerere.rikkahub

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.runtime.Composer
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import me.rerere.rikkahub.data.files.FileFolders
import java.io.File
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.disk.DiskCache
import okio.Path.Companion.toOkioPath
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import okhttp3.OkHttpClient
import me.rerere.common.android.appTempFolder
import me.rerere.common.android.Logging
import com.whl.quickjs.android.QuickJSLoader
import me.rerere.rikkahub.di.appModule
import me.rerere.rikkahub.di.dataSourceModule
import me.rerere.rikkahub.di.repositoryModule
import me.rerere.rikkahub.di.viewModelModule
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.video.VideoGenerationCoordinator
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.service.WebServerService
import me.rerere.rikkahub.utils.CrashHandler
import me.rerere.rikkahub.utils.ProcessExitReporter
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.workspace.WorkspaceManager
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

private const val TAG = "RikkaHubApp"

const val CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID = "chat_completed"
const val CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID = "chat_live_update"
const val WEB_SERVER_NOTIFICATION_CHANNEL_ID = "web_server"

class RikkaHubApp : Application(), SingletonImageLoader.Factory {
    internal val startupAppearance by lazy {
        get<AppScope>().async(Dispatchers.IO) {
            runCatching {
                val settings = get<SettingsStore>().settingsFlow.first { !it.init }
                me.rerere.rikkahub.ui.theme.prepareStartupAppearance(this@RikkaHubApp, settings)
            }.onFailure { Log.w(TAG, "Initial palette preparation failed", it) }
            Unit
        }
    }
    @OptIn(coil3.annotation.ExperimentalCoilApi::class)
    override fun newImageLoader(context: Context): ImageLoader {
        val client = get<OkHttpClient>()
        return ImageLoader.Builder(context.applicationContext)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(32L * 1024 * 1024).build() }
            .diskCache {
                DiskCache.Builder().directory(File(context.cacheDir, "image_cache").toOkioPath())
                    .maxSizeBytes(128L * 1024 * 1024).build()
            }
            .crossfade(true)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { client }, cacheStrategy = { CacheControlCacheStrategy() }))
                if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
                add(SvgDecoder.Factory(scaleToDensity = true))
            }.build()
    }

    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this)
        Logging.initialize(this, me.rerere.rikkahub.utils.diagnosticClientInfo(this))
        // Must complete before Room, SettingsStore and any background consumers open files.
        kotlinx.coroutines.runBlocking {
            try {
                me.rerere.rikkahub.data.sync.BackupRestoreManager.applyBeforeInitialization(
                    this@RikkaHubApp, me.rerere.rikkahub.utils.JsonInstant)
            } catch (error: me.rerere.rikkahub.data.sync.RestoreFailedException) {
                Logging.logSoftwareError(TAG, "restore backup", error)
            }
        }
        startKoin {
            androidLogger()
            androidContext(this@RikkaHubApp)
            workManagerFactory()
            modules(appModule, viewModelModule, dataSourceModule, repositoryModule)
        }
        this.createNotificationChannel()
        me.rerere.rikkahub.ui.theme.initializeBundledEmoji(this, get<AppScope>())
        me.rerere.rikkahub.ui.theme.verifyLocalFonts(this, get<AppScope>())

        // install crash handler
        get<AppScope>().launch(Dispatchers.IO) {
            CrashHandler.importPreviousCrash(this@RikkaHubApp)
            runCatching { ProcessExitReporter.importHistory(this@RikkaHubApp) }
                .onFailure { Log.w(TAG, "Unable to read historical process exits", it) }
        }

        // Init QuickJS native library
        QuickJSLoader.init()

        // delete temp files
        deleteTempFiles()

        // cleanup stale tool output files
        cleanupToolOutputs()

        // cleanup workspace temp dirs (proot + rootfs /tmp)
        cleanupWorkspaceTempDirs()

        // check workspace integrity (mark workspaces with missing files as broken after backup restore)
        checkWorkspaceIntegrity()

        // sync upload files to DB
        syncManagedFiles()

        // Resume asynchronous video tasks after process death or app updates.
        recoverVideoGenerationTasks()

        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<me.rerere.rikkahub.data.knowledge.KnowledgeImportCoordinator>().recoverOrphanedImports()
            }.onFailure { Log.e(TAG, "Knowledge import recovery failed", it) }
        }

        // Start WebServer if enabled in settings
        startWebServerIfEnabled()

        // Increment launch count
        incrementLaunchCount()
        startupAppearance.start()

        // Composer.setDiagnosticStackTraceMode(ComposeStackTraceMode.Auto)
    }

    private fun incrementLaunchCount() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                val store = get<SettingsStore>()
                store.settingsFlow.first { !it.init }
                store.update { it.copy(launchCount = it.launchCount + 1) }
                Log.i(TAG, "incrementLaunchCount: ${store.settingsFlow.value.launchCount}")
            }.onFailure {
                Log.e(TAG, "incrementLaunchCount failed", it)
                Logging.logSoftwareError(TAG, "incrementLaunchCount", it)
            }
        }
    }

    private fun cleanupWorkspaceTempDirs() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<WorkspaceManager>().cleanupAllTempDirs()
            }.onFailure {
                Log.e(TAG, "cleanupWorkspaceTempDirs failed", it)
                Logging.logSoftwareError(TAG, "cleanupWorkspaceTempDirs", it)
            }
        }
    }

    private fun checkWorkspaceIntegrity() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<WorkspaceRepository>().checkIntegrity()
            }.onFailure {
                Log.e(TAG, "checkWorkspaceIntegrity failed", it)
                Logging.logSoftwareError(TAG, "checkWorkspaceIntegrity", it)
            }
        }
    }

    private fun deleteTempFiles() {
        get<AppScope>().launch(Dispatchers.IO) {
            val dir = appTempFolder
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    private fun cleanupToolOutputs() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                val dir = File(filesDir, FileFolders.TOOL_OUTPUTS)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
            }
        }
    }

    private fun syncManagedFiles() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                get<FilesManager>().syncFolder()
            }.onFailure {
                Log.e(TAG, "syncManagedFiles failed", it)
                Logging.logSoftwareError(TAG, "syncManagedFiles", it)
            }
        }
    }

    private fun recoverVideoGenerationTasks() {
        get<AppScope>().launch(Dispatchers.IO) {
            runCatching {
                me.rerere.rikkahub.data.files.AtomicMediaFileStore.cleanupStalePartials(
                    File(filesDir, FileFolders.GENERATED_VIDEOS))
                get<VideoGenerationCoordinator>().recoverTasks()
            }.onFailure {
                Log.e(TAG, "recoverVideoGenerationTasks failed", it)
                Logging.logSoftwareError(TAG, "recoverVideoGenerationTasks", it)
            }
        }
    }

    private fun startWebServerIfEnabled() {
        get<AppScope>().launch {
            runCatching {
                delay(500)
                val settings = get<SettingsStore>().settingsFlow.first { !it.init }
                if (settings.webServerEnabled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@RikkaHubApp,
                            android.Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        Log.w(TAG, "startWebServerIfEnabled: notification permission not granted, skipping")
                        return@launch
                    }
                    if (Build.VERSION.SDK_INT >= 37 &&
                        !settings.webServerLocalhostOnly &&
                        ContextCompat.checkSelfPermission(
                            this@RikkaHubApp,
                            android.Manifest.permission.ACCESS_LOCAL_NETWORK
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        Log.w(TAG, "startWebServerIfEnabled: local network permission not granted, skipping")
                        return@launch
                    }
                    val intent = Intent(this@RikkaHubApp, WebServerService::class.java).apply {
                        action = WebServerService.ACTION_START
                        putExtra(WebServerService.EXTRA_PORT, settings.webServerPort)
                        putExtra(WebServerService.EXTRA_LOCALHOST_ONLY, settings.webServerLocalhostOnly)
                    }
                    startForegroundService(intent)
                }
            }.onFailure {
                Log.e(TAG, "startWebServerIfEnabled failed", it)
                Logging.logSoftwareError(TAG, "startWebServerIfEnabled", it)
            }
        }
    }

    private fun createNotificationChannel() {
        val notificationManager = NotificationManagerCompat.from(this)
        val chatCompletedChannel = NotificationChannelCompat
            .Builder(
                CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_HIGH
            )
            .setName(getString(R.string.notification_channel_chat_completed))
            .setVibrationEnabled(true)
            .build()
        notificationManager.createNotificationChannel(chatCompletedChannel)

        val chatLiveUpdateChannel = NotificationChannelCompat
            .Builder(
                CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_LOW
            )
            .setName(getString(R.string.notification_channel_chat_live_update))
            .setVibrationEnabled(false)
            .build()
        notificationManager.createNotificationChannel(chatLiveUpdateChannel)

        val webServerChannel = NotificationChannelCompat
            .Builder(WEB_SERVER_NOTIFICATION_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.notification_channel_web_server))
            .setVibrationEnabled(false)
            .setShowBadge(false)
            .build()
        notificationManager.createNotificationChannel(webServerChannel)
    }

    override fun onTerminate() {
        super.onTerminate()
        get<AppScope>().cancel()
        stopService(Intent(this, WebServerService::class.java))
    }
}

class AppScope : CoroutineScope by CoroutineScope(
    SupervisorJob()
        + Dispatchers.Main
        + CoroutineName("AppScope")
        + CoroutineExceptionHandler { _, e ->
        Log.e(TAG, "AppScope exception", e)
        Logging.logSoftwareError(TAG, "AppScope", e)
    }
)
