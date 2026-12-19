package me.rerere.workspace

import android.system.ErrnoException
import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativeWorkspaceProcessTest {
    @Test
    fun unicodeArgumentsAndOutputUseStandardUtf8() {
        val process = start(listOf("/system/bin/sh", "-c", "printf '你好，workspace 🙂'"))
        val result = process.readResult(timeoutMillis = 5_000)

        assertEquals(0, result.exitCode)
        assertEquals("你好，workspace 🙂", result.stdout)
    }

    @Test
    fun timeoutSignalsTheWholeProcessGroupAndReapsTheLeader() {
        val process = start(listOf("/system/bin/sh", "-c", "sleep 30 & echo $!; wait"))
        val result = process.readResult(timeoutMillis = 150)
        val childPid = result.stdout.trim().toInt()

        assertTrue(result.timedOut)
        assertEquals(-1, result.exitCode)
        assertTrue("child process $childPid survived group termination", waitUntilDead(childPid))
    }

    private fun start(command: List<String>): Process {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cacheDir = File(context.cacheDir, "workspace-process-test").apply { mkdirs() }
        return requireNotNull(NativeWorkspaceProcess.start(
            command = command,
            directory = cacheDir,
            environment = mapOf("PATH" to "/system/bin", "LANG" to "C.UTF-8", "LC_ALL" to "C.UTF-8"),
        )) { "Native workspace launcher was not loaded in the Android test process" }
    }

    private fun waitUntilDead(pid: Int): Boolean {
        repeat(100) {
            try {
                Os.kill(pid, 0)
            } catch (error: ErrnoException) {
                if (error.errno == android.system.OsConstants.ESRCH) return true
                throw error
            }
            Thread.sleep(20)
        }
        return false
    }
}
