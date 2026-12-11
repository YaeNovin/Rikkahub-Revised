package me.rerere.rikkahub

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.openai.ChatCompletionsAPI
import me.rerere.ai.provider.providers.openai.ResponseAPI
import me.rerere.ai.ui.*
import me.rerere.ai.util.KeyRoulette
import me.rerere.rikkahub.data.files.preprocessGeminiAudio
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.sin

/** Entirely synthetic and offline. No settings, account credentials, or chat database are read. */
class Sub2ApiAudioRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = TextView(this).apply { text = "正在验证 Gemini 音频…"; textSize = 20f; setPadding(32, 64, 32, 32) }
        setContentView(label)
        lifecycleScope.launch(Dispatchers.IO) {
            val results = mutableListOf<JsonObject>()
            val directory = File(filesDir, "sub2-audio-fixture-${System.nanoTime()}").apply { mkdirs() }
            try {
                val raw = createWave(File(directory, "original.wav"))
                val original = raw.readBytes()
                val converted = preprocessGeminiAudio(raw, File(directory, "converted.wav"), 1024 * 1024)
                checkWave(converted)
                check(raw.readBytes().contentEquals(original))
                results += buildJsonObject { put("test", "48k stereo WAV to 16k mono; original unchanged"); put("passed", true) }
                val aac = encodeAac(original.copyOfRange(44, original.size), File(directory, "original.m4a"))
                val aacBytes = aac.readBytes()
                val decoded = preprocessGeminiAudio(aac, File(directory, "decoded.wav"), 1024 * 1024)
                checkWave(decoded)
                check(aac.readBytes().contentEquals(aacBytes))
                results += buildJsonObject { put("test", "AAC M4A decoder to bounded PCM WAV"); put("passed", true) }

                var sent: JsonObject? = null
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    val request = chain.request()
                    sent = Buffer().let { request.body!!.writeTo(it); Json.parseToJsonElement(it.readUtf8()).jsonObject }
                    val answer = if (request.url.encodedPath.endsWith("responses"))
                        """{"id":"r","model":"gemini-4-carbon","output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":"ok"}]}]}"""
                    else """{"id":"c","model":"gemini-4-carbon","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
                    Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Fixture")
                        .body(answer.toResponseBody()).build()
                }.build()
                try {
                    for (response in listOf(false, true)) for (file in listOf(raw, aac, decoded)) {
                        val provider = ProviderSetting.OpenAI(baseUrl = "https://offline.fixture/v1", apiKey = "synthetic",
                            gatewayType = GatewayType.SUB2API, useResponseApi = response)
                        val mime = if (file.extension == "m4a") "audio/mp4" else "audio/wav"
                        val messages = listOf(UIMessage(role = MessageRole.USER, parts = listOf(
                            UIMessagePart.Audio(file.toURI().toString(), buildJsonObject { put("mime_type", mime) }))))
                        val params = TextGenerationParams(Model(modelId = "gemini-4-carbon"))
                        if (response) ResponseAPI(client).generateText(provider, messages, params)
                        else ChatCompletionsAPI(client, KeyRoulette.default()).generateText(provider, messages, params)
                        val content = requireNotNull(sent)[if (response) "input" else "messages"]!!.jsonArray.single()
                            .jsonObject["content"]!!.jsonArray.single().jsonObject
                        val data = (if (response) content else content["file"]!!.jsonObject)["file_data"]!!.jsonPrimitive.content
                        check(Base64.getDecoder().decode(data.substringAfter(',')).contentEquals(file.readBytes()))
                        results += buildJsonObject { put("test", "${if (response) "Responses" else "Chat"} raw ${file.name}"); put("passed", true) }
                    }
                } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
                val report = buildJsonObject { put("passed", true); put("results", JsonArray(results)) }
                File(filesDir, "sub2-audio-results.json").writeText(report.toString())
                withContext(Dispatchers.Main) { label.text = "Gemini 音频验证通过：${results.size} 项" }
            } catch (error: Throwable) {
                File(filesDir, "sub2-audio-results.json").writeText(buildJsonObject {
                    put("passed", false); put("error", error.stackTraceToString()); put("results", JsonArray(results))
                }.toString())
                withContext(Dispatchers.Main) { label.text = "音频验证失败：${error.javaClass.simpleName}" }
            } finally { directory.deleteRecursively() }
        }
    }

    private fun createWave(target: File): File {
        val pcm = ByteBuffer.allocate(48000 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(48000) { i ->
            pcm.putShort((sin(i * 2 * Math.PI * 440 / 48000) * 12000).toInt().toShort())
            pcm.putShort((sin(i * 2 * Math.PI * 880 / 48000) * 12000).toInt().toShort())
        }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(pcm.capacity() + 36); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(2); putInt(48000); putInt(192000); putShort(4); putShort(16)
            put("data".toByteArray()); putInt(pcm.capacity())
        }.array()
        target.outputStream().use { it.write(header); it.write(pcm.array()) }
        return target
    }

    private fun checkWave(file: File) {
        val buffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        check(buffer.getInt(24) == 16000 && buffer.getShort(22).toInt() == 1 && buffer.getShort(34).toInt() == 16)
        check(buffer.getInt(40) in 30000..36000)
        var energy = 0L
        buffer.position(44)
        while (buffer.remaining() >= 2) { val sample = buffer.short.toLong(); energy += sample * sample }
        check(energy > 1000000)
    }

    private fun encodeAac(pcm: ByteArray, target: File): File {
        val codec = MediaCodec.createEncoderByType("audio/mp4a-latm")
        val muxer = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            val format = MediaFormat.createAudioFormat("audio/mp4a-latm", 48000, 2).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            val info = MediaCodec.BufferInfo()
            var position = 0
            var track = -1
            var inputDone = false
            val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
            while (true) {
                check(android.os.SystemClock.elapsedRealtime() < deadline) { "Synthetic AAC encoder timed out" }
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(10000)
                    if (index >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(index)).apply { clear() }
                        val size = minOf(buffer.remaining(), pcm.size - position)
                        buffer.put(pcm, position, size)
                        codec.queueInputBuffer(index, 0, size, position.toLong() * 1000000 / 192000,
                            if (size == 0) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        position += size; inputDone = size == 0
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 10000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true
                } else if (index >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val buffer = requireNotNull(codec.getOutputBuffer(index))
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buffer, info)
                    }
                    val done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(index, false)
                    if (done) break
                }
            }
        } finally {
            runCatching { codec.stop() }; codec.release()
            if (started) muxer.stop()
            muxer.release()
        }
        return target
    }
}
