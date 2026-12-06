package me.rerere.rikkahub.di

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.HttpHeaders
import io.pebbletemplates.pebble.PebbleEngine
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import io.requery.android.database.sqlite.SQLiteCustomExtension
import kotlinx.serialization.json.Json
import me.rerere.ai.provider.ProviderManager
import me.rerere.common.http.AcceptLanguageBuilder
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.data.ai.AIRequestInterceptor
import me.rerere.rikkahub.data.ai.RequestLoggingInterceptor
import me.rerere.rikkahub.data.ai.RequestStatisticsRecorder
import me.rerere.rikkahub.data.ai.transformers.AssistantTemplateLoader
import me.rerere.rikkahub.data.ai.GenerationHandler
import me.rerere.rikkahub.data.ai.ChatImageGenerationService
import me.rerere.rikkahub.data.ai.transformers.TemplateTransformer
import me.rerere.rikkahub.data.ai.transforms.KnowledgeRetrievalTransformer
import me.rerere.rikkahub.data.ai.transforms.MemoryRetrievalTransformer
import me.rerere.rikkahub.data.knowledge.KnowledgeDocumentImporter
import me.rerere.rikkahub.data.memory.MemoryEmbeddingService
import me.rerere.rikkahub.data.memory.MemoryExtractionService
import me.rerere.rikkahub.data.memory.ConversationMemoryIndexService
import me.rerere.rikkahub.data.api.RikkaHubAPI
import me.rerere.rikkahub.data.api.SponsorAPI
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.LargeRowOpenHelperFactory
import me.rerere.rikkahub.data.repository.VideoGenerationTaskRepository
import me.rerere.rikkahub.data.video.VideoGenerationCoordinator
import me.rerere.rikkahub.data.video.VideoGenerationWorker
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.db.fts.SimpleDictManager
import me.rerere.rikkahub.data.db.migrations.Migration_6_7
import me.rerere.rikkahub.data.db.migrations.Migration_11_12
import me.rerere.rikkahub.data.db.migrations.Migration_13_14
import me.rerere.rikkahub.data.db.migrations.Migration_14_15
import me.rerere.rikkahub.data.db.migrations.Migration_15_16
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.sync.webdav.WebDavSync
import me.rerere.search.SearchService
import me.rerere.rikkahub.data.sync.S3Sync
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.dsl.module
import org.koin.androidx.workmanager.dsl.worker
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit

val dataSourceModule = module {
    single { me.rerere.rikkahub.web.WebSettings(get(), get(), get()) }
    single { me.rerere.rikkahub.ui.pages.log.LogAnalysisStore(get()) }
    single { me.rerere.rikkahub.data.ai.MediaGenerationService(get(), get()) }
    single {
        SettingsStore(context = get(), scope = get())
    }

    single {
        val context: Context = get()
        Room.databaseBuilder(context, AppDatabase::class.java, "rikka_hub")
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(Migration_6_7, Migration_11_12, Migration_13_14, Migration_14_15, Migration_15_16,
                me.rerere.rikkahub.data.db.migrations.Migration_42_43)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    val dictDir = SimpleDictManager.extractDict(context)
                    val cursor = db.query("SELECT jieba_dict(?)", arrayOf(dictDir.absolutePath))
                    cursor.use {
                        if (it.moveToFirst()) {
                            val result = it.getString(0)
                            val success = result?.trimEnd('/') == dictDir.absolutePath.trimEnd('/')
                            if (!success) {
                                android.util.Log.e(
                                    "DataSourceModule",
                                    "jieba_dict failed: $result, path=${dictDir.absolutePath}"
                                )
                            }
                        }
                    }
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS message_fts USING fts5(
                            text,
                            node_id UNINDEXED,
                            message_id UNINDEXED,
                            conversation_id UNINDEXED,
                            title UNINDEXED,
                            update_at UNINDEXED,
                            tokenize = 'simple'
                        )
                        """.trimIndent()
                    )
                }
            })
            .openHelperFactory(LargeRowOpenHelperFactory(
                RequerySQLiteOpenHelperFactory(
                    listOf(
                RequerySQLiteOpenHelperFactory.ConfigurationOptions { options ->
                    options.customExtensions.add(
                        SQLiteCustomExtension(
                            context.applicationInfo.nativeLibraryDir + "/libsimple",
                            null
                        )
                    )
                    options
                }
            ))))
            .build()
    }

    single {
        AssistantTemplateLoader(settingsStore = get())
    }

    single {
        PebbleEngine.Builder()
            .loader(get<AssistantTemplateLoader>())
            .defaultLocale(Locale.getDefault())
            .autoEscaping(false)
            .build()
    }

    single { TemplateTransformer(engine = get()) }

    single { KnowledgeRetrievalTransformer(repository = get(), providerManager = get()) }

    single {
        MemoryRetrievalTransformer(
            repository = get(),
            providerManager = get(),
            conversationMemoryIndexService = get(),
        )
    }

    single { MemoryEmbeddingService(repository = get(), providerManager = get()) }
    single { me.rerere.rikkahub.data.ai.transformers.LorebookVectorMatcher(providerManager = get()) }

    single { ConversationMemoryIndexService(dao = get(), providerManager = get(), memoryRepository = get()) }

    single {
        MemoryExtractionService(
            providerManager = get(),
            memoryEmbeddingService = get(),
            memoryRepository = get(),
            conversationMemoryDAO = get(),
            json = get(),
        )
    }

    single {
        KnowledgeDocumentImporter(
            context = get(),
            repository = get(),
            providerManager = get(),
            settingsStore = get(),
        )
    }

    single { me.rerere.rikkahub.data.knowledge.KnowledgeImportCoordinator(get(), get(), get(), get()) }
    worker { parameters ->
        me.rerere.rikkahub.data.knowledge.KnowledgeImportWorker(get(), parameters.get(), get(), get())
    }

    single {
        get<AppDatabase>().conversationDao()
    }

    single {
        get<AppDatabase>().memoryDao()
    }

    single {
        get<AppDatabase>().genMediaDao()
    }

    single {
        get<AppDatabase>().messageNodeDao()
    }

    single {
        get<AppDatabase>().managedFileDao()
    }

    single {
        get<AppDatabase>().favoriteDao()
    }

    single {
        get<AppDatabase>().workspaceDao()
    }

    single {
        get<AppDatabase>().folderDao()
    }

    single {
        get<AppDatabase>().requestStatDao()
    }

    single {
        RequestStatisticsRecorder(get())
    }

    single {
        get<AppDatabase>().knowledgeBaseDao()
    }

    single {
        get<AppDatabase>().conversationMemoryDao()
    }

    single {
        get<AppDatabase>().videoGenerationTaskDao()
    }

    single { get<AppDatabase>().githubRepositoryCacheDao() }

    single {
        VideoGenerationTaskRepository(get())
    }

    single {
        VideoGenerationCoordinator(
            context = get(),
            repository = get(),
            providerManager = get(),
        )
    }

    worker { parameters ->
        VideoGenerationWorker(
            appContext = get(),
            workerParameters = parameters.get(),
            repository = get(),
            settingsStore = get(),
            providerManager = get(),
            filesManager = get(),
            client = get(),
        )
    }

    single {
        MessageFtsManager(get())
    }

    single { McpManager(settingsStore = get(), appScope = get(), filesManager = get(), appEventBus = get()) }

    single {
        GenerationHandler(
            context = get(),
            providerManager = get(),
            json = get(),
            knowledgeBaseRepository = get(),
            knowledgeRetrievalTransformer = get(),
            requestStatisticsRecorder = get(),
            imageTools = get(),
        )
    }

    single<OkHttpClient> {
        val acceptLang = AcceptLanguageBuilder.fromAndroid(get())
            .build()
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(120, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .followSslRedirects(true)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                val requestBuilder = originalRequest.newBuilder()
                    .addHeader(HttpHeaders.AcceptLanguage, acceptLang)

                if (originalRequest.header(HttpHeaders.UserAgent) == null) {
                    requestBuilder.addHeader(HttpHeaders.UserAgent, "RikkaHub-Android/${BuildConfig.VERSION_NAME}")
                }
                if (originalRequest.header(HttpHeaders.Accept)
                        ?.contains("text/event-stream", ignoreCase = true) == true
                ) {
                    requestBuilder
                        .header(HttpHeaders.CacheControl, "no-cache")
                        .header(HttpHeaders.AcceptEncoding, "identity")
                }

                chain.proceed(requestBuilder.build())
            }
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                val contentTypeHeader = request.header("Content-Type")
                if (
                    contentTypeHeader != null &&
                    contentTypeHeader.contains(";") &&
                    contentTypeHeader.substringBefore(";").trim().equals("application/json", ignoreCase = true)
                ) {
                    chain.proceed(
                        request.newBuilder()
                            .header("Content-Type", contentTypeHeader.substringBefore(";").trim())
                            .build()
                    )
                } else {
                    chain.proceed(request)
                }
            }
            .addInterceptor(RequestLoggingInterceptor(get()))
            .addInterceptor(AIRequestInterceptor())
            .build().also { SearchService.init(it, get()) }
    }

    single {
        SponsorAPI.create(get())
    }

    single {
        ProviderManager(client = get(), context = get())
    }

    single { ChatImageGenerationService(providerManager = get(), filesManager = get(), generationKeepAlive = get()) }
    single { get<AppDatabase>().chatImageToolTaskDao() }
    single { me.rerere.rikkahub.data.ai.ChatImageToolCoordinator(get(), get(), get(), get(), get(), get<me.rerere.rikkahub.AppScope>()) }

    single {
        WebDavSync(
            settingsStore = get(),
            json = get(),
            context = get(),
            httpClient = get()
        )
    }

    single<HttpClient> {
        HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(20, TimeUnit.SECONDS)
                    readTimeout(10, TimeUnit.MINUTES)
                    writeTimeout(120, TimeUnit.SECONDS)
                    followSslRedirects(true)
                    followRedirects(true)
                    retryOnConnectionFailure(true)
                }
            }
        }
    }

    single {
        S3Sync(
            settingsStore = get(),
            json = get(),
            context = get(),
            httpClient = get()
        )
    }

    single<Retrofit> {
        Retrofit.Builder()
            .baseUrl("https://api.rikka-ai.com")
            .addConverterFactory(get<Json>().asConverterFactory("application/json; charset=UTF8".toMediaType()))
            .build()
    }

    single<RikkaHubAPI> {
        get<Retrofit>().create(RikkaHubAPI::class.java)
    }
}
