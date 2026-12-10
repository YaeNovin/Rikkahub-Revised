package me.rerere.rikkahub

import me.rerere.workspace.readResult
import org.junit.Assert.*
import org.junit.Test

class WorkspaceStdinDeviceTest {
    @Test fun noInputClosesStdinInsteadOfWaitingUntilTimeout() {
        val process = ProcessBuilder("/system/bin/sh", "-c", "cat; printf finished").start()
        val result = process.readResult(2_000)
        assertFalse(result.timedOut)
        assertEquals(0, result.exitCode)
        assertEquals("finished", result.stdout)
    }

    @Test fun suppliedInputIsWrittenAndThenClosed() {
        val process = ProcessBuilder("/system/bin/sh", "-c", "cat").start()
        val result = process.readResult(2_000, "synthetic-input".toByteArray(Charsets.UTF_8))
        assertFalse(result.timedOut)
        assertEquals(0, result.exitCode)
        assertEquals("synthetic-input", result.stdout)
    }
}
