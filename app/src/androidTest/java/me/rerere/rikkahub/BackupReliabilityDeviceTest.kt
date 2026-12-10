package me.rerere.rikkahub

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.SQLiteConfiguration
import io.requery.android.database.sqlite.SQLiteDatabase
import io.requery.android.database.sqlite.SQLiteDatabaseConfiguration
import me.rerere.rikkahub.data.sync.DatabaseBackup
import me.rerere.rikkahub.data.sync.PendingRestore
import me.rerere.rikkahub.data.sync.RestoreFailedException
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Every database/file lives in a unique fixture directory; no user backup is applied. */
class BackupReliabilityDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun fixture(block: (SupportSQLiteOpenHelper, File) -> Unit) {
        val name = "backup-fixture-${UUID.randomUUID()}.db"
        val folder = File(context.cacheDir, "backup-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        val helper = RequerySQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE sample(id INTEGER PRIMARY KEY, value INTEGER NOT NULL)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build())
        helper.setWriteAheadLoggingEnabled(true)
        try { block(helper, folder) }
        finally { helper.close(); context.deleteDatabase(name); folder.deleteRecursively() }
    }

    private fun count(database: SupportSQLiteDatabase): Int = database.query("SELECT count(*) FROM sample").use {
        check(it.moveToFirst()); it.getInt(0)
    }

    private fun openCopy(file: File): SQLiteDatabase = SQLiteDatabase.openDatabase(
        SQLiteConfiguration.configure(context, SQLiteDatabaseConfiguration(file.path, SQLiteDatabase.OPEN_READWRITE)),
        null,
    ) { error("Invalid snapshot fixture") }

    @Test fun committedWalIsIncludedInStandaloneSnapshotAndLegacyWalImport() = fixture { helper, folder ->
        val live = helper.writableDatabase
        live.query("PRAGMA wal_autocheckpoint=0").use { assertTrue(it.moveToFirst()) }
        live.execSQL("INSERT INTO sample VALUES(1, 10)")
        val database = context.getDatabasePath(File(live.path).name)
        assertTrue(File(database.path + "-wal").length() > 0)
        val snapshot = File(folder, "snapshot.db")
        DatabaseBackup.createSnapshot(live, snapshot)
        assertEquals(1, count(live))
        DatabaseBackup.normalize(context, snapshot)
        openCopy(snapshot).use { copy ->
            assertEquals(1, count(copy))
        }
        val legacy = File(folder, "legacy.db")
        database.copyTo(legacy)
        File(database.path + "-wal").copyTo(File(legacy.path + "-wal"))
        DatabaseBackup.normalize(context, legacy)
        openCopy(legacy).use { copy ->
            assertEquals(1, count(copy))
        }
        assertFalse(File(legacy.path + "-wal").exists())
        assertEquals(1, count(live))
    }

    @Test fun snapshotsStayConsistentWhileTransactionsContinue() = fixture { helper, folder ->
        val live = helper.writableDatabase
        val started = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val writer = Thread {
            try {
                for (id in 1..200) {
                    live.beginTransaction()
                    try {
                        live.execSQL("INSERT INTO sample VALUES(?, ?)", arrayOf(id, id * 10))
                        live.setTransactionSuccessful()
                    } finally { live.endTransaction() }
                    if (id == 10) started.countDown()
                }
            } catch (error: Throwable) { failure.set(error); started.countDown() }
        }.apply { start() }
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS))
            repeat(3) { index ->
                val snapshot = File(folder, "concurrent-$index.db")
                DatabaseBackup.createSnapshot(live, snapshot)
                DatabaseBackup.normalize(context, snapshot)
                openCopy(snapshot).use { copy ->
                    assertTrue(count(copy) in 10..200)
                    copy.query("SELECT count(*) FROM sample WHERE value != id * 10").use {
                        assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
                    }
                }
            }
        } finally { writer.join(20_000) }
        assertFalse(writer.isAlive)
        failure.get()?.let { throw AssertionError(it) }
        assertEquals(200, count(live))
    }

    @Test fun roomSnapshotPassesTheSameSchemaAndExtensionValidationAsLiveDatabase() {
        val name = "backup-room-${UUID.randomUUID()}.db"
        val folder = File(context.cacheDir, "backup-room-${UUID.randomUUID()}").apply { mkdirs() }
        val room = AppDatabaseFactory.create(context, name)
        try {
            val snapshot = File(folder, "staged.db")
            DatabaseBackup.createSnapshot(room.openHelper.writableDatabase, snapshot)
            DatabaseBackup.normalize(context, snapshot)
            val staged = AppDatabaseFactory.create(context, snapshot.path)
            try {
                DatabaseBackup.checkpoint(staged.openHelper.writableDatabase)
                staged.openHelper.writableDatabase.query("SELECT name FROM sqlite_master WHERE name='message_fts'").use {
                    assertTrue(it.moveToFirst())
                }
            } finally { staged.close() }
            DatabaseBackup.removeSidecars(snapshot)
        } finally { room.close(); context.deleteDatabase(name); folder.deleteRecursively() }
    }

    @Test fun failedStartupRestoreRollsBackOnlyFixtureFiles() = runBlocking {
        val folder = File(context.cacheDir, "pending-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val live = File(folder, "databases/rikka_hub").apply { parentFile!!.mkdirs(); writeText("original") }
            val restore = PendingRestore(File(folder, "staging"), live, File(folder, "files"))
            val staging = restore.createStagingDirectory()
            File(staging, "payload/database/rikka_hub").apply { parentFile!!.mkdirs(); writeText("replacement") }
            File(staging, "settings.json").writeText("fixture")
            restore.publish(staging)
            val error = runCatching { restore.apply { error("synthetic failed settings write") } }.exceptionOrNull()
            assertTrue(error is RestoreFailedException)
            assertEquals("original", live.readText())
            assertFalse(restore.apply { fail("Failed restore must not replay") })
        } finally { folder.deleteRecursively() }
    }
}
