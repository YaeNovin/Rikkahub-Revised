package me.rerere.ai.provider.providers.openai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.*
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.json
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64
import java.io.RandomAccessFile

class Sub2ApiAudioTest {
    @get:Rule val temp = TemporaryFolder()
    private val setting = ProviderSetting.OpenAI(baseUrl = "https://relay.test/v1", gatewayType = GatewayType.SUB2API)
    private val model = Model(modelId = "gemini-4-carbon")
    private val params = TextGenerationParams(model)
    private val bytes = "RIFF\u0004\u0000\u0000\u0000WAVEfmt synthetic audio".toByteArray()
    private fun audio(mime: String = "audio/wav", payload: ByteArray = bytes) =
        UIMessagePart.Audio("data:$mime;base64," + Base64.getEncoder().encodeToString(payload))
    private fun message(vararg parts: UIMessagePart) = UIMessage(role = MessageRole.USER, parts = parts.toList())
    private fun chat(messages: List<UIMessage>, provider: ProviderSetting.OpenAI = setting, p: TextGenerationParams = params) =
        ChatCompletionsAPI(OkHttpClient(), KeyRoulette.default()).buildMediaChatCompletionRequest(messages, p, provider)

    @Test fun `sub2api chat and responses advertise audio only and exclude non audio Gemini models`() {
        for (responses in listOf(false, true)) {
            val provider = setting.copy(useResponseApi = responses)
            for (id in listOf("gemini-1.5-pro", "gemini-2.5-flash", "gemini-3.8-flash", "gemini-4-neon", "gemini-4-hydrogen")) {
                val support = resolveMediaInputSupport(Model(modelId = id), provider)
                assertTrue(id, support.audio); assertTrue(support.sub2ApiAudio); assertFalse(support.video)
            }
            for (id in listOf("gpt-6.2", "gemini-1.0-pro", "gemini-pro", "gemini-2.5-flash-preview-tts", "gemini-4-live", "gemini-4-image")) {
                assertFalse(id, resolveMediaInputSupport(Model(modelId = id), provider).sub2ApiAudio)
            }
        }
        assertFalse(resolveMediaInputSupport(model.copy(type = ModelType.IMAGE), setting).audio)
        assertFalse(resolveMediaInputSupport(model, setting.copy(gatewayType = GatewayType.NEWAPI)).audio)
        assertFalse(resolveMediaInputSupport(model, setting.copy(baseUrl = "https://api.openai.com/v1")).audio)
    }

    @Test fun `gateway recognition hint and model override use the same attachment support`() {
        val auto = setting.copy(gatewayType = GatewayType.AUTO)
        assertFalse(resolveMediaInputSupport(model, auto).audio)
        assertTrue(resolveMediaInputSupport(model, auto, GatewayType.SUB2API).audio)
        assertTrue(resolveMediaInputSupport(model.copy(providerOverwrite = auto), ProviderSetting.Google(), GatewayType.SUB2API).sub2ApiAudio)
        assertFalse(resolveMediaInputSupport(model.copy(providerOverwrite = ProviderSetting.Claude()), setting).audio)
    }

    @Test fun `both wire dialects carry the original bytes and correct MIME without mislabelling as an image`() {
        val input = message(UIMessagePart.Text("Listen"), audio(), UIMessagePart.Text("Compare"))
        val chatParts = chat(listOf(input))["messages"]!!.jsonArray.single().jsonObject["content"]!!.jsonArray
        assertEquals(listOf("text", "file", "text"), chatParts.map { it.jsonObject["type"]!!.jsonPrimitive.content })
        val responseParts = ResponseAPI(OkHttpClient()).buildRequestBody(setting.copy(useResponseApi = true), listOf(input), params, false)
            .getValue("input").jsonArray.single().jsonObject["content"]!!.jsonArray
        assertEquals(listOf("input_text", "input_file", "input_text"), responseParts.map { it.jsonObject["type"]!!.jsonPrimitive.content })
        val file = chatParts[1].jsonObject["file"]!!.jsonObject
        assertEquals(file, JsonObject(responseParts[1].jsonObject.filterKeys { it != "type" }))
        val data = file["file_data"]!!.jsonPrimitive.content
        assertTrue(data.startsWith("data:audio/wav;base64,"))
        assertArrayEquals(bytes, Base64.getDecoder().decode(data.substringAfter(',')))
        assertFalse(chatParts.toString().contains("image_url")); assertFalse(responseParts.toString().contains("input_audio"))
    }

    @Test fun `audio only multi audio and history replay retain every user audio in order`() {
        val messages = listOf(message(audio()), UIMessage.assistant("first reply"), message(audio(), audio()))
        val user = chat(messages)["messages"]!!.jsonArray.filter { it.jsonObject["role"] == JsonPrimitive("user") }
        assertEquals(listOf(1, 2), user.map { it.jsonObject["content"]!!.jsonArray.size })
    }

    @Test fun `self describing supported containers preserve their original bytes`() {
        val headers = mapOf("mp3" to "ID3tag".toByteArray(), "aiff" to "FORM1234AIFFdata".toByteArray(),
            "aac" to byteArrayOf(0xff.toByte(), 0xf1.toByte(), 0x50), "ogg" to "OggSdata".toByteArray(),
            "opus" to "OggSOpusHead".toByteArray(), "flac" to "fLaCdata".toByteArray(),
            "m4a" to "1234ftypM4A data".toByteArray(), "webm" to byteArrayOf(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()))
        for ((format, payload) in headers) {
            val body = chat(listOf(message(audio("audio/$format", payload))))
            val file = body["messages"]!!.jsonArray.single().jsonObject["content"]!!.jsonArray.single().jsonObject["file"]!!.jsonObject
            val uri = file["file_data"]!!.jsonPrimitive.content
            assertArrayEquals(format, payload, Base64.getDecoder().decode(uri.substringAfter(',')))
        }
    }

    @Test fun `unsupported routes video header mismatches raw PCM and malformed base64 fail before sending`() {
        for (part in listOf(audio("audio/mpeg"), audio("audio/l16"), audio(payload = byteArrayOf()),
            UIMessagePart.Audio("data:audio/wav;base64,!!!!"), UIMessagePart.Video("data:video/mp4;base64,AAEC"))) {
            assertThrows(IllegalArgumentException::class.java) { chat(listOf(message(part))) }
        }
        assertThrows(IllegalArgumentException::class.java) { chat(listOf(message(audio())), setting.copy(gatewayType = GatewayType.GENERIC)) }
        assertThrows(IllegalArgumentException::class.java) {
            chat(listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(audio()))))
        }
    }

    @Test fun `all history audio shares one bounded budget and cancelled encoding stops`() {
        val file = temp.newFile("large.wav")
        RandomAccessFile(file, "rw").use { it.write(bytes); it.setLength(8 * 1024 * 1024) }
        val part = UIMessagePart.Audio(file.toURI().toString())
        assertThrows(IllegalArgumentException::class.java) { chat(listOf(message(part), message(part))) }
        assertThrows(CancellationException::class.java) {
            ChatCompletionsAPI(OkHttpClient(), KeyRoulette.default()).buildMediaChatCompletionRequest(listOf(message(part)), params, setting) {
                throw CancellationException("fixture cancellation")
            }
        }
    }

    @Test fun `preprocessing is opt in serializable and never emitted as a provider parameter`() {
        assertFalse(json.decodeFromString<ProviderSetting.OpenAI>("{}").preprocessGeminiAudio)
        val saved = setting.copy(preprocessGeminiAudio = true)
        assertTrue(json.decodeFromString<ProviderSetting.OpenAI>(json.encodeToString(saved)).preprocessGeminiAudio)
        assertFalse(chat(listOf(message(audio())), saved).containsKey("preprocessGeminiAudio"))
    }

    @Test fun `stream and non stream sends use the same file contract on both endpoint paths`() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            val stream = Buffer().let { request.body!!.writeTo(it); json.parseToJsonElement(it.readUtf8()).jsonObject["stream"] == JsonPrimitive(true) }
            val response = if (stream) "data: [DONE]\n\n" else if (request.url.encodedPath.endsWith("responses"))
                """{"id":"r","model":"gemini-4-carbon","output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":"ok"}]}]}"""
            else """{"id":"c","model":"gemini-4-carbon","choices":[{"index":0,"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .header("Content-Type", if (stream) "text/event-stream" else "application/json")
                .body(response.toResponseBody((if (stream) "text/event-stream" else "application/json").toMediaType())).build()
        }.build()
        try {
            val input = listOf(message(audio()))
            val chat = ChatCompletionsAPI(client, KeyRoulette.default())
            chat.generateText(setting, input, params); chat.streamText(setting, input, params).toList()
            val responses = ResponseAPI(client)
            responses.generateText(setting.copy(useResponseApi = true), input, params)
            responses.streamText(setting.copy(useResponseApi = true), input, params).toList()
            assertEquals(listOf("/v1/chat/completions", "/v1/chat/completions", "/v1/responses", "/v1/responses"), requests.map { it.url.encodedPath })
            assertTrue(requests.all { request -> Buffer().let { request.body!!.writeTo(it); it.readUtf8().contains("file_data") } })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }
}
