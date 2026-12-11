package me.rerere.rikkahub.data.files

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer

/** Explicit opt-in import conversion; never transcribes audio or uploads an intermediate file. */
internal suspend fun preprocessGeminiAudio(source: File, target: File, maxBytes: Long): File {
    val context = currentCoroutineContext()
    val deadline = SystemClock.elapsedRealtime() + 60_000
    fun checkActive() {
        context.ensureActive()
        check(SystemClock.elapsedRealtime() < deadline) { "音频预处理超时，请缩短音频或关闭预处理。" }
    }
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    var sink: PcmWaveSink? = null
    try {
        extractor.setDataSource(source.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("文件中没有可解码的音频轨道。")
        extractor.selectTrack(track)
        val input = extractor.getTrackFormat(track)
        val mime = requireNotNull(input.getString(MediaFormat.KEY_MIME))
        fun openSink(format: MediaFormat): PcmWaveSink {
            val encoding = if (format.containsKey("pcm-encoding")) format.getInteger("pcm-encoding") else 2
            require(encoding == 2 || encoding == 4) { "设备返回了不支持的 PCM 编码，请使用原格式上传。" }
            return PcmWaveSink(target, format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT), encoding == 4, maxBytes)
        }
        if (mime == "audio/raw") {
            sink = openSink(input)
            val buffer = ByteBuffer.allocate(256 * 1024)
            while (true) {
                checkActive()
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                buffer.position(0); buffer.limit(size)
                sink.write(buffer)
                if (!extractor.advance()) break
            }
        } else {
            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            codec.configure(input, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                checkActive()
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(index))
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime.coerceAtLeast(0), 0)
                            extractor.advance()
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    check(sink == null) { "音频在解码期间改变了 PCM 格式，请使用原格式上传。" }
                    sink = openSink(codec.outputFormat)
                } else if (index >= 0) {
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            if (sink == null) sink = openSink(codec.outputFormat)
                            val buffer = requireNotNull(codec.getOutputBuffer(index))
                            buffer.position(info.offset); buffer.limit(info.offset + info.size)
                            sink.write(buffer)
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    } finally { codec.releaseOutputBuffer(index, false) }
                }
            }
        }
        checkActive()
        requireNotNull(sink).finish()
        sink.close(); sink = null
        return target
    } catch (error: Throwable) {
        runCatching { sink?.close() }; sink = null
        target.delete()
        throw error
    } finally {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        extractor.release()
    }
}
