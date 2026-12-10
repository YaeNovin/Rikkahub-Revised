package me.rerere.rikkahub.data.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.migration.SettingsJsonMigrator
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.files.FileFolders
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/** Stage every selected resource before publishing. Live databases are never overwritten. */
internal object BackupRestoreManager {
    private val mutex = Mutex()
    private fun pending(context: Context) = PendingRestore(
        File(context.noBackupFilesDir, "backup-restore"), context.getDatabasePath("rikka_hub"), context.filesDir,
    )

    suspend fun stage(context: Context, archive: File, items: Collection<Enum<*>>, json: Json) = withContext(Dispatchers.IO) {
        require(BackupPolicy.isValidSelection(items)) { "Workspace backups require a database backup" }
        mutex.withLock {
            val restore = pending(context)
            val staging = restore.createStagingDirectory()
            try {
                val database = File(staging, "payload/database/rikka_hub")
                val seen = hashSetOf<String>()
                val budget = BackupRestoreBudget()
                var selected = 0
                ZipFile(archive).use { zip ->
                    for (entry in zip.entries()) {
                        currentCoroutineContext().ensureActive()
                        budget.beginEntry(entry)
                        if (entry.isDirectory) continue
                        val target = when (entry.name) {
                            BackupPolicy.SETTINGS_ENTRY -> if (BackupPolicy.hasScope(items, BackupScope.TOKENS)) File(staging, "settings.json") else null
                            DatabaseBackup.ARCHIVE_DATABASE -> if (BackupPolicy.hasScope(items, BackupScope.DATABASE)) database else null
                            DatabaseBackup.WAL -> if (BackupPolicy.hasScope(items, BackupScope.DATABASE)) File(database.path + "-wal") else null
                            DatabaseBackup.SHM -> null
                            else -> {
                                val relative = attachmentPath(entry.name, items)
                                relative?.let { PendingRestore.resolveInside(File(staging, "payload/files"), it) }
                            }
                        } ?: continue
                        require(seen.add(target.canonicalPath)) { "Duplicate backup target" }
                        check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(target).use { output ->
                                budget.copyCurrentEntry(input, output)
                                output.fd.sync()
                            }
                        }
                        selected++
                    }
                }
                require(selected > 0) { "No selected data found in backup" }
                require(!BackupPolicy.hasScope(items, BackupScope.DATABASE) || database.isFile) { "Selected database is missing from backup" }
                require(!BackupPolicy.hasScope(items, BackupScope.TOKENS) || File(staging, "settings.json").isFile) { "Selected settings are missing from backup" }
                require(!File(database.path + "-wal").exists() || database.exists()) { "Backup WAL has no database" }
                if (database.exists()) {
                    DatabaseBackup.normalize(context, database)
                    val room = AppDatabaseFactory.create(context, database.absolutePath)
                    try { DatabaseBackup.checkpoint(room.openHelper.writableDatabase) } finally { room.close() }
                    DatabaseBackup.removeSidecars(database)
                }
                File(staging, "settings.json").takeIf { it.exists() }?.let { file ->
                    require(file.length() <= 16L * 1024 * 1024) { "Settings backup is too large" }
                    val settings = json.decodeFromString<Settings>(SettingsJsonMigrator.migrate(file.readText()))
                    require(!settings.init) { "Backup settings are not initialized" }
                    PendingRestore.writeDurably(file, json.encodeToString(settings))
                }
                currentCoroutineContext().ensureActive()
                restore.publish(staging)
            } finally { staging.deleteRecursively() }
        }
    }

    internal fun attachmentPath(name: String, items: Collection<Enum<*>>): String? {
        if (name.startsWith("${BackupPolicy.WORKSPACES_DIRECTORY}/")) {
            if (!BackupPolicy.workspaceBackupAllowed(items)) return null
            val relative = BackupPolicy.workspaceRestoreRelativePath(name)
                ?: error("Invalid workspace backup path")
            return "${BackupPolicy.WORKSPACES_DIRECTORY}/$relative"
        }
        if (!BackupPolicy.hasScope(items, BackupScope.ATTACHMENTS)) return null
        val folder = name.substringBefore('/')
        if (folder !in setOf(FileFolders.UPLOAD, FileFolders.SKILLS, FileFolders.FONTS, BackupPolicy.GENERATED_IMAGES_DIRECTORY)) return null
        val relative = BackupPolicy.safeRelativePath(name, folder) ?: error("Invalid attachment backup path")
        require(folder in setOf(FileFolders.SKILLS, BackupPolicy.GENERATED_IMAGES_DIRECTORY) || '/' !in relative) { "Invalid nested attachment" }
        return "$folder/$relative"
    }

    suspend fun applyBeforeInitialization(context: Context, json: Json) = withContext(Dispatchers.IO) {
        pending(context).apply { settings ->
            SettingsStore.restoreBeforeInitialization(context, json.decodeFromString<Settings>(settings))
        }
    }
}
