package me.rerere.workspace

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

interface WorkspaceShellRunner {
    fun execute(context: WorkspaceShellContext): WorkspaceCommandResult
}

data class WorkspaceShellContext(
    val root: String,
    val command: String,
    val cwd: String,
    val filesDir: File,
    val linuxDir: File,
    val tempDir: File,
    val workingDir: File,
    val timeoutMillis: Long,
    val stdin: ByteArray? = null,
    val bindMounts: List<WorkspaceBindMount> = emptyList(),
)

class HostShellRunner : WorkspaceShellRunner {
    override fun execute(context: WorkspaceShellContext): WorkspaceCommandResult {
        // Android's inherited environment differs by release and may contain a
        // caller-controlled PATH. Use a deterministic Toybox path for host
        // commands so Android 9-17 behave consistently.
        val shell = defaultShell()
        val command = listOf(shell, "-c", context.command)
        val process = startWorkspaceProcess(command, context.workingDir) { environment ->
            environment["PATH"] = "/system/bin:/system/xbin:/vendor/bin:/bin:/usr/bin"
            environment["SHELL"] = shell
            environment["HOME"] = context.workingDir.absolutePath
            environment["TMPDIR"] = context.tempDir.absolutePath
            environment["LANG"] = "C.UTF-8"
            environment["LC_ALL"] = "C.UTF-8"
            environment["TERM"] = "dumb"
        }
        return process.readResult(context.timeoutMillis, context.stdin)
    }

    private fun defaultShell(): String =
        SHELL_CANDIDATES.firstOrNull { File(it).isFile && File(it).canExecute() }
            ?: SHELL_CANDIDATES.firstOrNull { File(it).isFile }
            ?: "sh"

    private companion object {
        private val SHELL_CANDIDATES = listOf(
            "/system/bin/sh",
            "/vendor/bin/sh",
            "/bin/sh",
        )
    }
}

// 单个流保留的最大字符数, 防止命令疯狂输出导致 OOM 或撑爆 LLM 上下文
const val MAX_OUTPUT_CHARS = 128 * 1024

fun Process.readResult(timeoutMillis: Long, stdin: ByteArray? = null): WorkspaceCommandResult {
    val stdout = StreamCollector(inputStream)
    val stderr = StreamCollector(errorStream)
    val stdinWriter = stdin?.let { bytes -> StreamWriter(outputStream, bytes) }
    if (stdinWriter == null) runCatching { outputStream.close() }
    try {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis.coerceAtLeast(1L))
        var finished = false
        while (!finished) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Workspace command interrupted")
            val remainingNanos = deadline - System.nanoTime()
            if (remainingNanos <= 0) break
            finished = waitFor(minOf(remainingNanos, TimeUnit.MILLISECONDS.toNanos(PROCESS_WAIT_POLL_MILLIS)), TimeUnit.NANOSECONDS)
        }
        if (finished) (this as? WorkspaceProcessGroupLifecycle)?.cleanupProcessGroup()
        if (!finished) {
            // Native Android launches own a process group; terminate the whole command tree,
            // allowing children to flush and exit before escalating to SIGKILL.
            destroy()
            if (!waitFor(PROCESS_TERMINATION_GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
                destroyForcibly()
                runCatching { waitFor(PROCESS_TERMINATION_GRACE_MILLIS, TimeUnit.MILLISECONDS) }
            }
            (this as? WorkspaceProcessGroupLifecycle)?.cleanupProcessGroup()
        }
        stdinWriter?.join(1_000)
        stdout.join(1_000)
        stderr.join(1_000)
        // A command that escaped its process group must not leave collector threads blocked
        // forever on inherited descriptors after the command deadline has elapsed.
        runCatching { inputStream.close() }
        runCatching { errorStream.close() }
        runCatching { outputStream.close() }
        stdout.join(250)
        stderr.join(250)
        return WorkspaceCommandResult(
            exitCode = if (finished) exitValue() else -1,
            stdout = stdout.text(),
            stderr = stderr.text(),
            timedOut = !finished,
            truncated = stdout.truncated || stderr.truncated,
        )
    } catch (e: InterruptedException) {
        // Coroutine cancellation interrupts this worker. Restore the flag after reaping so
        // the caller still observes cancellation rather than a normal command result.
        val restoreInterrupt = Thread.interrupted()
        try {
            destroy()
            val finished = runCatching { waitFor(PROCESS_TERMINATION_GRACE_MILLIS, TimeUnit.MILLISECONDS) }.getOrDefault(false)
            if (!finished) {
                destroyForcibly()
                runCatching { waitFor(PROCESS_TERMINATION_GRACE_MILLIS, TimeUnit.MILLISECONDS) }
            }
        } finally {
            runCatching { inputStream.close() }
            runCatching { errorStream.close() }
            runCatching { outputStream.close() }
            stdinWriter?.join(1_000)
            stdout.join(1_000)
            stderr.join(1_000)
            if (restoreInterrupt) Thread.currentThread().interrupt()
        }
        throw e
    }
}

private const val PROCESS_TERMINATION_GRACE_MILLIS = 250L
private const val PROCESS_WAIT_POLL_MILLIS = 50L

private class StreamWriter(
    private val stream: java.io.OutputStream,
    private val bytes: ByteArray,
) {
    private val thread = Thread {
        try {
            stream.use { output ->
                output.write(bytes)
                output.flush()
            }
        } catch (_: IOException) {
            // 子进程提前退出或被强杀时 stdin 可能关闭, 忽略即可, 退出状态会由进程本身返回
        }
    }.apply {
        isDaemon = true
        start()
    }

    fun join(millis: Long) = thread.join(millis)
}

private class StreamCollector(
    stream: InputStream,
    private val maxChars: Int = MAX_OUTPUT_CHARS,
) {
    private val builder = StringBuilder()

    @Volatile
    var truncated = false
        private set

    private val thread = Thread {
        try {
            InputStreamReader(stream, StandardCharsets.UTF_8).buffered().use { reader ->
                val buffer = CharArray(4096)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    // 超出上限后继续读到 EOF 并丢弃，否则管道写满会阻塞子进程导致其无法退出
                    synchronized(builder) {
                        var offset = 0
                        if (builder.isNotEmpty() && builder.last().isHighSurrogate() &&
                            read > 0 && buffer[0].isLowSurrogate()) {
                            if (builder.length < maxChars) {
                                builder.append(buffer[0])
                            } else {
                                // Do not leave half of a supplementary Unicode character at the cap.
                                builder.setLength(builder.length - 1)
                                truncated = true
                            }
                            offset = 1
                        }
                        val remaining = (maxChars - builder.length).coerceAtLeast(0)
                        var count = minOf(read - offset, remaining)
                        if (count > 0 && offset + count < read && buffer[offset + count - 1].isHighSurrogate()) {
                            count--
                        }
                        if (count > 0) builder.append(buffer, offset, count)
                        if (offset + count < read) truncated = true
                    }
                }
            }
        } catch (_: IOException) {
            // 进程被强杀（超时/取消）时流会被关闭，阻塞中的 read 会抛 InterruptedIOException 等，
            // 保留已读取的内容即可；不能让异常逃逸，否则会触发线程默认异常处理导致应用崩溃
        }
    }.apply {
        // 设为 daemon: 即使 proot grandchild 残留 fd 导致 read() 永久阻塞, 也不会阻止 JVM 退出
        isDaemon = true
        start()
    }

    fun join(millis: Long) = thread.join(millis)

    fun text(): String = synchronized(builder) { builder.toString() }
}
