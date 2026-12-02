package me.rerere.rikkahub

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.ai.tools.local.createTextToSpeechTool
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.pages.setting.components.TTSProviderConfigure
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.tts.controller.AudioPlayer
import me.rerere.tts.controller.TtsController
import me.rerere.tts.model.*
import me.rerere.tts.provider.*
import org.junit.*
import org.junit.Assert.*
import java.io.DataInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/** Synthetic accounts and loopback responses only; refuses to run in user QA/release packages. */
class SpeechServicesDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var host: ComponentActivity

    @Before fun launchIsolatedHost() {
        check(context.packageName.endsWith(".revised.speechqa")) { "Use scripts/speech-device-qa.init.gradle" }
        val app = context.applicationContext as Application
        val resumed = CountDownLatch(1)
        val callback = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity.javaClass == ComponentActivity::class.java) { host = activity as ComponentActivity; resumed.countDown() }
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        }
        instrumentation.runOnMainSync { app.registerActivityLifecycleCallbacks(callback) }
        try {
            val command = "am start -W -f 0x10008000 -n ${context.packageName}/androidx.activity.ComponentActivity"
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
            check(resumed.await(20, TimeUnit.SECONDS)) { "Speech QA host did not resume" }
        } finally { instrumentation.runOnMainSync { app.unregisterActivityLifecycleCallbacks(callback) } }
    }

    @After fun closeHost() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    private fun record(name: String, values: JsonObject) {
        val folder = File(context.filesDir, "speech-qa").apply { mkdirs() }
        File(folder, "$name.json").writeText(values.toString())
    }

    @Test fun providerFormsAndNewControlsWorkInBothThemes() = runBlocking {
        SpeechFixtureServer().use { server ->
            val eleven = server.elevenSetting()
            val providers = listOf<TTSProviderSetting>(TTSProviderSetting.OpenAI(), TTSProviderSetting.Gemini(model = "gemini-3.8-flash-tts"),
                TTSProviderSetting.SystemTTS(), TTSProviderSetting.MiniMax(model = "speech-2.8-hd", streaming = false),
                TTSProviderSetting.MiMo(), TTSProviderSetting.Step(model = "stepaudio-3-tts"),
                TTSProviderSetting.Qwen(model = "qwen-audio-3.1-tts-flash"), eleven,
                TTSProviderSetting.FishAudio(), TTSProviderSetting.Groq(), TTSProviderSetting.XAI())
            var current by mutableStateOf<TTSProviderSetting>(providers.first())
            var dark by mutableStateOf(false)
            compose.runOnUiThread { host.setContent {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides dark) {
                        Surface(Modifier.fillMaxSize()) {
                            TTSProviderConfigure(current, Modifier.safeDrawingPadding().padding(12.dp)) { current = it }
                        }
                    }
                }
            } }
            for (mode in listOf(false, true)) for (provider in providers) {
                compose.runOnUiThread { dark = mode; current = provider }
                compose.waitForIdle()
                compose.onNodeWithText("当前语音模型", substring = true).assertExists()
                if (provider is TTSProviderSetting.ElevenLabs) {
                    compose.onNodeWithText("自定义风格强度").performScrollTo()
                    compose.onNode(isToggleable()).performClick()
                    compose.waitForIdle()
                    assertEquals(0f, (current as TTSProviderSetting.ElevenLabs).style)
                    val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
                    val folder = File(context.filesDir, "speech-qa").apply { mkdirs() }
                    File(folder, "eleven-${if (mode) "dark" else "light"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                if (provider is TTSProviderSetting.Qwen) {
                    compose.onAllNodes(hasSetTextAction()).onLast().performScrollTo().performTextReplacement("en")
                    compose.waitForIdle()
                    assertEquals("en", (current as TTSProviderSetting.Qwen).languageHint)
                }
            }
            record("forms", buildJsonObject { put("provider_types", providers.size); put("theme_cases", providers.size * 2); put("passed", true) })
        }
    }

    @Test fun realHttpRequestsUseTypedToolArgumentsForEveryCloudService() = runBlocking {
        SpeechFixtureServer().use { server ->
            val providers = listOf<TTSProviderSetting>(
                TTSProviderSetting.OpenAI(baseUrl = server.base + "/openai/v1", apiKey = "fixture", responseFormat = "wav", voice = "voice_fixture"),
                TTSProviderSetting.Gemini(baseUrl = server.base + "/google/v1beta", apiKey = "fixture", model = "gemini-3.8-flash-tts"),
                TTSProviderSetting.MiniMax(baseUrl = server.base + "/minimax/v1", apiKey = "fixture", model = "speech-2.8-hd", streaming = false, format = "wav", sampleRate = 24000),
                TTSProviderSetting.MiMo(baseUrl = server.base + "/mimo/v1", apiKey = "fixture", streaming = false, format = "wav"),
                TTSProviderSetting.Step(baseUrl = server.base + "/step/v1", apiKey = "fixture", model = "stepaudio-3-tts", responseFormat = "wav"),
                TTSProviderSetting.Qwen(baseUrl = server.base + "/qwen/api/v1", apiKey = "fixture", model = "qwen-audio-3.1-tts-flash", voice = "longanhuan_v3.1", languageHint = "en"),
                server.elevenSetting(),
                TTSProviderSetting.FishAudio(baseUrl = server.base + "/fish/v1", apiKey = "fixture", format = "wav"),
                TTSProviderSetting.Groq(baseUrl = server.base + "/groq/v1", apiKey = "fixture"),
                TTSProviderSetting.XAI(baseUrl = server.base + "/xai/v1", apiKey = "fixture", format = "wav"),
            )
            val manager = TTSManager(context)
            val results = buildJsonArray {
                for (provider in providers) {
                    val caps = provider.speechToolCapabilities()
                    var request: TTSRequest? = null
                    val tool = createTextToSpeechTool(provider, { provider }) { spoken, _ -> request = spoken }
                    val args = buildJsonObject {
                        put("text", "Speech QA: 123, ABC and symbols.")
                        if (caps.delivery != SpeechDelivery.NONE) put("delivery", "calm")
                        if (caps.volumeRange != null) put("volume", 1.2)
                        if (provider is TTSProviderSetting.MiniMax) put("normalization", "quality")
                        if (provider is TTSProviderSetting.Step) put("normalization", "enhanced")
                        if (provider is TTSProviderSetting.XAI) put("normalization", "on")
                        if (caps.styleRange != null) { put("style", 0.4); put("speaker_boost", false) }
                    }
                    tool.execute(args)
                    val audio = withTimeout(15000) { withContext(Dispatchers.IO) { manager.generateSpeech(provider, requireNotNull(request)).toList() } }
                    assertTrue(audio.any { it.data.isNotEmpty() })
                    val sent = server.requests.last { !it.path.endsWith("/models") }
                    val body = Json.parseToJsonElement(sent.body).jsonObject
                    when (provider) {
                        is TTSProviderSetting.OpenAI -> { assertEquals("voice_fixture", body["voice"]!!.jsonObject["id"]!!.jsonPrimitive.content); assertEquals(AudioFormat.WAV, audio.first().format) }
                        is TTSProviderSetting.Gemini -> { assertEquals(AudioFormat.WAV, audio.first().format); assertTrue(body.toString().contains("speech_metadata")) }
                        is TTSProviderSetting.MiniMax -> assertEquals("quality", body["text_normalization_mode"]!!.jsonPrimitive.content)
                        is TTSProviderSetting.Step -> { assertEquals("/step/v1/audio/speech", sent.path); assertEquals("enhanced", body["text_normalization"]!!.jsonPrimitive.content) }
                        is TTSProviderSetting.Qwen -> { assertEquals(AudioFormat.PCM, audio.first().format); assertEquals("en", body["input"]!!.jsonObject["language_hints"]!!.jsonArray.single().jsonPrimitive.content) }
                        is TTSProviderSetting.ElevenLabs -> { val voice = body["voice_settings"]!!.jsonObject; assertFalse(voice["use_speaker_boost"]!!.jsonPrimitive.boolean); assertEquals(0.4f, voice["style"]!!.jsonPrimitive.float, 0f) }
                        is TTSProviderSetting.XAI -> { assertTrue(body["text_normalization"]!!.jsonPrimitive.boolean); assertEquals(AudioFormat.WAV, audio.first().format) }
                        else -> Unit
                    }
                    add(buildJsonObject { put("provider", caps.provider); put("path", sent.path); put("bytes", audio.sumOf { it.data.size }); put("format", audio.first().format.name) })
                }
            }
            record("http", buildJsonObject { put("cloud_services", results); put("live_vendor_accounts", false); put("passed", true) })
        }
    }

    @Test fun wavAndMp3FixturesDecodeAndPlayerStopResponds() = runBlocking {
        val player = withContext(Dispatchers.Main) { AudioPlayer(context) }
        try {
            for ((format, bytes) in listOf(AudioFormat.WAV to speechWav(), AudioFormat.MP3 to silentMp3())) {
                withTimeout(15000) { withContext(Dispatchers.Main) { player.play(TTSResponse(bytes, format)) } }
                assertEquals(PlaybackStatus.Ended, player.playbackState.value.status)
                assertTrue(player.playbackState.value.durationMs > 100)
            }
        } finally { withContext(Dispatchers.Main) { player.release() } }
        SpeechFixtureServer().use { server ->
            val controller = withContext(Dispatchers.Main) { TtsController(context, TTSManager(context)) }
            try {
                withContext(Dispatchers.Main) {
                    controller.setProvider(TTSProviderSetting.OpenAI(baseUrl = server.base + "/openai/v1", apiKey = "fixture", responseFormat = "wav"))
                    controller.speak(TTSRequest("Testing long playback. ".repeat(40), delivery = "calm"))
                }
                withTimeout(15000) { controller.playbackState.first { it.status == PlaybackStatus.Playing } }
                val start = SystemClock.elapsedRealtime()
                withContext(Dispatchers.Main) { controller.pause(); controller.resume(); controller.stop() }
                assertFalse(controller.isSpeaking.value)
                assertEquals(0, controller.totalChunks.value)
                assertTrue(SystemClock.elapsedRealtime() - start < 1500)
            } finally { withContext(Dispatchers.Main) { controller.dispose() } }
        }
        record("playback", buildJsonObject { put("wav", true); put("mp3", true); put("pause_resume_stop", true) })
    }

    @Test fun cancellingBlockedSseReleasesTheNetworkCall() = runBlocking {
        SpeechFixtureServer(stall = true).use { server ->
            val provider = TTSProviderSetting.Qwen(baseUrl = server.base + "/qwen/api/v1", apiKey = "fixture", model = "qwen-audio-3.1-tts-flash")
            val start = SystemClock.elapsedRealtime()
            var cancelled = false
            try { withTimeout(700) { withContext(Dispatchers.IO) { TTSManager(context).generateSpeech(provider, TTSRequest("Cancellation QA")).toList() } } }
            catch (_: TimeoutCancellationException) { cancelled = true }
            assertTrue(cancelled)
            assertTrue("Blocked SSE did not cancel promptly", SystemClock.elapsedRealtime() - start < 3500)
            record("cancellation", buildJsonObject { put("elapsed_ms", SystemClock.elapsedRealtime() - start); put("passed", true) })
        }
    }

    @Test fun installedSystemEngineProducesPlayableSpeech() = runBlocking {
        val engines = context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
        Assume.assumeTrue("No installed system speech engine", engines.isNotEmpty())
        val audio = withTimeout(45000) { withContext(Dispatchers.Main) {
            TTSManager(context).generateSpeech(TTSProviderSetting.SystemTTS(), TTSRequest("语音服务测试完成。", speed = 1.1f, pitch = 1)).toList()
        } }
        assertTrue(audio.sumOf { it.data.size } > 44)
        val player = withContext(Dispatchers.Main) { AudioPlayer(context) }
        try { withTimeout(20000) { withContext(Dispatchers.Main) { player.play(TTSResponse(audio.flatMap { it.data.asIterable() }.toByteArray(), AudioFormat.WAV)) } } }
        finally { withContext(Dispatchers.Main) { player.release() } }
        record("system", buildJsonObject { put("engine_count", engines.size); put("audio_bytes", audio.sumOf { it.data.size }); put("passed", true) })
    }
}

private data class SpeechRecordedRequest(val path: String, val body: String)

private class SpeechFixtureServer(private val stall: Boolean = false) : AutoCloseable {
    private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val base = "http://127.0.0.1:${socket.localPort}"
    val requests = java.util.Collections.synchronizedList(mutableListOf<SpeechRecordedRequest>())
    private val worker = thread(name = "speech-http-fixture", isDaemon = true) {
        while (!socket.isClosed) try { socket.accept().use(::handle) } catch (_: Exception) { if (socket.isClosed) break }
    }
    suspend fun elevenSetting(): TTSProviderSetting.ElevenLabs {
        val setting = TTSProviderSetting.ElevenLabs(baseUrl = "$base/eleven/v1", apiKey = "fixture", model = "eleven_v4")
        val metadata = SpeechModelCatalog().fetch(setting.speechModelSource()!!).metadata.single()
        return setting.copy(modelMetadata = metadata)
    }
    private fun handle(client: Socket) {
        client.soTimeout = 5000
        val input = client.getInputStream()
        fun line(): String {
            val text = StringBuilder()
            while (text.length < 8192) { val ch = input.read(); if (ch < 0 || ch == 10) break; if (ch != 13) text.append(ch.toChar()) }
            return text.toString()
        }
        val request = line().split(' ')
        if (request.size < 2) return
        var length = 0
        while (true) { val header = line(); if (header.isEmpty()) break; if (header.startsWith("Content-Length:", true)) length = header.substringAfter(':').trim().toInt() }
        check(length in 0..2_000_000)
        val body = ByteArray(length).also { DataInputStream(input).readFully(it) }.toString(Charsets.UTF_8)
        val path = request[1].substringBefore('?')
        requests.add(SpeechRecordedRequest(path, body))
        val wav = speechWav()
        val b64 = Base64.getEncoder().encodeToString(wav)
        val (mime, bytes) = when {
            path.endsWith("/models") -> "application/json" to """[{"model_id":"eleven_v4","can_do_text_to_speech":true,"can_use_style":true,"can_use_speaker_boost":true,"maximum_text_length_per_request":10000}]""".toByteArray()
            "/minimax/" in path -> "application/json" to """{"base_resp":{"status_code":0},"data":{"audio":"${wav.joinToString("") { "%02x".format(it.toInt() and 255) }}","status":2},"extra_info":{"audio_sample_rate":24000}}""".toByteArray()
            "/mimo/" in path -> "application/json" to """{"choices":[{"finish_reason":"stop","message":{"audio":{"data":"$b64"}}}]}""".toByteArray()
            "/google/" in path -> "application/json" to """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"inlineData":{"mimeType":"audio/wav","data":"$b64"}}]}}]}""".toByteArray()
            "/qwen/" in path -> "text/event-stream" to ("data: {\"output\":{\"audio\":{\"data\":\"${Base64.getEncoder().encodeToString(wav.copyOfRange(44, wav.size))}\"}}}\n\n" +
                if (stall) "" else "data: {\"output\":{\"finish_reason\":\"stop\"}}").toByteArray()
            "/eleven/" in path -> "audio/mpeg" to silentMp3()
            else -> "audio/wav" to wav
        }
        val output = client.getOutputStream()
        if (stall && "/qwen/" in path) {
            output.write("HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n${bytes.size.toString(16)}\r\n".toByteArray())
            output.write(bytes); output.write("\r\n".toByteArray()); output.flush()
            input.read() // The application's cancellation must close this connection.
        } else {
            output.write("HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            output.write(bytes); output.flush()
        }
    }
    override fun close() { socket.close(); worker.join(1000) }
}

private fun speechWav(): ByteArray {
    val samples = 7200
    val bytes = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray()).putInt(16)
        .putShort(1).putShort(1).putInt(24000).putInt(48000).putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2)
    repeat(samples) { bytes.putShort((sin(it * 2 * PI * 440 / 24000) * 1200).toInt().toShort()) }
    return bytes.array()
}

/** Valid silent MPEG-1 Layer III frames: no reservoir and zero spectral coefficients. */
private fun silentMp3(): ByteArray = ByteArray(417 * 40).also { bytes ->
    repeat(40) { n -> val at = n * 417; bytes[at] = 0xff.toByte(); bytes[at + 1] = 0xfb.toByte(); bytes[at + 2] = 0x90.toByte() }
}
