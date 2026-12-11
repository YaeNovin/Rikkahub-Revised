package me.rerere.rikkahub.data.files

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Bounded streaming PCM conversion. No whole-file PCM buffer is retained. */
internal class PcmWaveSink(
    private val target: File,
    private val sourceRate: Int,
    private val channels: Int,
    private val floatPcm: Boolean,
    private val maxBytes: Long,
) : AutoCloseable {
    private val output: BufferedOutputStream
    private val frame: ByteArray
    private val frameView: ByteBuffer
    private var pending = 0
    private var frames = 0L
    private var nextPosition = 0L
    private var previous = 0f
    private var bytes = 0
    private var closed = false

    init {
        require(sourceRate in 8000..384000 && channels in 1..8 && maxBytes >= 46)
        frame = ByteArray(channels * if (floatPcm) 4 else 2)
        frameView = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
        target.outputStream().use { it.write(ByteArray(44)) }
        output = BufferedOutputStream(FileOutputStream(target, true), 64 * 1024)
    }

    fun write(buffer: ByteBuffer) {
        while (buffer.hasRemaining()) {
            val size = minOf(buffer.remaining(), frame.size - pending)
            buffer.get(frame, pending, size)
            pending += size
            if (pending == frame.size) {
                val samples = frameView.apply { position(0) }
                var mono = 0f
                repeat(channels) {
                    val sample = if (floatPcm) samples.float else samples.short.toFloat() / 32768f
                    require(sample.isFinite()) { "音频 PCM 数据无效。" }
                    mono += sample / channels
                }
                while (nextPosition <= frames * OUTPUT_RATE) {
                    val value = if (frames == 0L) mono else {
                        val fraction = (nextPosition - (frames - 1) * OUTPUT_RATE).toFloat() / OUTPUT_RATE
                        previous + (mono - previous) * fraction
                    }
                    emit(value)
                    nextPosition += sourceRate
                }
                previous = mono
                frames++
                pending = 0
            }
        }
    }

    private fun emit(value: Float) {
        require(bytes.toLong() + 46 <= maxBytes) { "预处理后的 WAV 超过音频附件预算，请缩短音频或关闭预处理后使用受支持的原格式。" }
        val sample = (value.coerceIn(-1f, 1f) * 32768f).roundToInt().coerceIn(-32768, 32767)
        output.write(sample and 255)
        output.write(sample shr 8 and 255)
        bytes += 2
    }

    fun finish() {
        check(pending == 0 && frames > 0) { "音频未产生完整的 PCM 数据。" }
        while (nextPosition < frames * OUTPUT_RATE) { emit(previous); nextPosition += sourceRate }
    }

    override fun close() {
        if (closed) return
        closed = true
        output.close()
        RandomAccessFile(target, "rw").use { it.write(pcmWaveHeader(bytes)) }
    }

    companion object { const val OUTPUT_RATE = 16000L }
}

internal fun pcmWaveHeader(bytes: Int): ByteArray = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
    put("RIFF".toByteArray()); putInt(bytes + 36); put("WAVEfmt ".toByteArray())
    putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000); putShort(2); putShort(16)
    put("data".toByteArray()); putInt(bytes)
}.array()
