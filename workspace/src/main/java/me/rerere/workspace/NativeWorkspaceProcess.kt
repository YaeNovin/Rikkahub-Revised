package me.rerere.workspace

import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Android process launcher that puts each command in its own process group.
 * Host-side JVM tests keep using ProcessBuilder when the Android JNI library is absent.
 */
internal object NativeWorkspaceProcess {
    private const val RUNNING = Int.MIN_VALUE
    private const val SIGCHECK = 0
    private const val SIGTERM = 15
    private const val SIGKILL = 9
    private val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("workspace") }.isSuccess
    }

    fun start(command: List<String>, directory: File, environment: Map<String, String>): Process? {
        if (!loaded || command.isEmpty()) return null
        val descriptors = nativeSpawn(
            command.first(),
            command.drop(1).toTypedArray(),
            directory.absolutePath,
            environment.map { (key, value) -> "$key=$value" }.toTypedArray(),
        )
        require(descriptors.size == 4) { "Native workspace launcher returned invalid descriptors" }
        val pid = descriptors[0]
        try {
            return GroupProcess(
                pid = pid,
                stdin = ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.adoptFd(descriptors[1])),
                stdout = ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.adoptFd(descriptors[2])),
                stderr = ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.adoptFd(descriptors[3])),
            )
        } catch (error: Throwable) {
            nativeSignalGroup(pid, SIGKILL)
            runCatching { nativeWaitFor(pid, 1_000) }
            descriptors.drop(1).forEach { fd -> if (fd >= 0) runCatching { nativeClose(fd) } }
            throw error
        }
    }

    private class GroupProcess(
        private val pid: Int,
        private val stdin: FileOutputStream,
        private val stdout: FileInputStream,
        private val stderr: FileInputStream,
    ) : Process(), WorkspaceProcessGroupLifecycle {
        @Volatile private var result: Int? = null

        override fun getOutputStream() = stdin
        override fun getInputStream() = stdout
        override fun getErrorStream() = stderr

        override fun waitFor(): Int {
            result?.let { return it }
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Workspace process wait interrupted")
                val next = nativeWaitFor(pid, 50)
                if (next != RUNNING) {
                    result = next
                    return next
                }
            }
        }

        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            result?.let { return true }
            val millis = unit.toMillis(timeout).coerceAtLeast(0L)
            val next = nativeWaitFor(pid, millis)
            if (next == RUNNING) return false
            result = next
            return true
        }

        override fun exitValue(): Int {
            result?.let { return it }
            val current = nativeWaitFor(pid, 0)
            if (current == RUNNING) throw IllegalThreadStateException("Workspace process is still running")
            result = current
            return current
        }

        override fun destroy() {
            if (result == null) nativeSignalGroup(pid, SIGTERM)
        }

        override fun destroyForcibly(): Process {
            if (result == null) nativeSignalGroup(pid, SIGKILL)
            return this
        }

        override fun isAlive(): Boolean = runCatching { exitValue() }.isFailure

        override fun cleanupProcessGroup() {
            nativeSignalGroup(pid, SIGTERM)
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(250)
            while (nativeSignalGroup(pid, SIGCHECK) && System.nanoTime() < deadline) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException("Workspace process cleanup interrupted")
                Thread.sleep(10)
            }
            if (nativeSignalGroup(pid, SIGCHECK)) nativeSignalGroup(pid, SIGKILL)
        }
    }

    @JvmStatic private external fun nativeSpawn(command: String, args: Array<String>, cwd: String, environment: Array<String>): IntArray
    @JvmStatic private external fun nativeWaitFor(pid: Int, timeoutMillis: Long): Int
    @JvmStatic private external fun nativeSignalGroup(pid: Int, signal: Int): Boolean
    @JvmStatic private external fun nativeClose(fd: Int)
}

internal fun startWorkspaceProcess(
    command: List<String>,
    directory: File,
    configureEnvironment: (MutableMap<String, String>) -> Unit,
): Process {
    val builder = ProcessBuilder(command).directory(directory).redirectErrorStream(false)
    configureEnvironment(builder.environment())
    return NativeWorkspaceProcess.start(command, directory, builder.environment()) ?: builder.start()
}

internal interface WorkspaceProcessGroupLifecycle {
    fun cleanupProcessGroup()
}
