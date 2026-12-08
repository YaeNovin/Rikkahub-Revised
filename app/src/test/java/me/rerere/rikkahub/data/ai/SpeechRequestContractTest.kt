package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.claude.ClaudeProvider
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.provider.providers.openai.OpenAIProvider
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.tools.local.createTextToSpeechTool
import me.rerere.rikkahub.data.ai.transformers.applyTimeReminder
import me.rerere.tts.provider.TTSProviderSetting
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class SpeechRequestContractTest {
    @Test fun `all chat protocols send the model contract only in the speech tool for generation and streaming`() = runBlocking {
        for (protocol in listOf("chat", "responses", "google", "interactions", "claude")) {
            val requests = mutableListOf<JsonObject>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val buffer = Buffer()
                chain.request().body!!.writeTo(buffer)
                requests += Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                // Inspect serialization without any live provider call or response-format dependency.
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(400).message("fixture")
                    .body("""{"error":{"message":"fixture"}}""".toResponseBody("application/json".toMediaType())).build()
            }.build()
            try {
                val speechProvider = TTSProviderSetting.MiMo(model = "mimo-v2.5-tts", apiKey = "speech-secret")
                val tool = createTextToSpeechTool(speechProvider, { speechProvider }) { _, _ -> error("No playback") }
                val settings: ProviderSetting = when (protocol) {
                    "google", "interactions" -> ProviderSetting.Google(baseUrl = "https://fixture.test/v1beta", apiKey = "chat-key",
                        gatewayType = GatewayType.GENERIC, useInteractionsApi = protocol == "interactions")
                    "claude" -> ProviderSetting.Claude(baseUrl = "https://fixture.test/v1", apiKey = "chat-key", gatewayType = GatewayType.GENERIC)
                    else -> ProviderSetting.OpenAI(baseUrl = "https://fixture.test/v1", apiKey = "chat-key",
                        gatewayType = GatewayType.GENERIC, useResponseApi = protocol == "responses")
                }
                @Suppress("UNCHECKED_CAST")
                val api: Provider<ProviderSetting> = when (settings) {
                    is ProviderSetting.Google -> GoogleProvider(client)
                    is ProviderSetting.Claude -> ClaudeProvider(client)
                    is ProviderSetting.OpenAI -> OpenAIProvider(client)
                } as Provider<ProviderSetting>
                val model = Model(modelId = when (protocol) {
                    "google", "interactions" -> "gemini-2.5-flash"
                    "claude" -> "claude-sonnet-4-5"
                    else -> "gpt-4.1"
                }, abilities = listOf(ModelAbility.TOOL))
                val params = TextGenerationParams(model = model, tools = listOf(tool))
                val user = UIMessage.user("Read hello").copy(createdAt = LocalDateTime(2026, 12, 8, 10, 0))
                val history = applyTimeReminder(listOf(UIMessage.system("User system instructions remain intact."), user), TimeZone.of("Asia/Shanghai"))
                for (stream in listOf(false, true)) {
                    try {
                        withTimeout(5_000) {
                            if (stream) api.streamText(settings, history, params).toList() else api.generateText(settings, history, params)
                        }
                        fail("Fixture returns an HTTP error")
                    } catch (error: Exception) {
                        assertEquals("$protocol stream=$stream\n${error.stackTraceToString()}", 400, error.providerStatusCode())
                    }
                    val body = requests.last()
                    val declarations = body.getValue("tools").jsonArray
                    val declared = when (protocol) {
                        "chat" -> declarations.single().jsonObject.getValue("function").jsonObject
                        "google" -> declarations.single().jsonObject.getValue("functionDeclarations").jsonArray.single().jsonObject
                        else -> declarations.single().jsonObject
                    }
                    assertEquals("text_to_speech", declared.getValue("name").jsonPrimitive.content)
                    assertEquals(tool.description, declared.getValue("description").jsonPrimitive.content)
                    val schema = (declared["parameters"] ?: declared["parametersJsonSchema"] ?: declared["input_schema"])!!.jsonObject
                    assertEquals(listOf("text"), schema.getValue("required").jsonArray.map { it.jsonPrimitive.content })
                    assertTrue("delivery" in schema.getValue("properties").jsonObject)
                    assertFalse(body.toString().contains("speech-secret"))
                    assertEquals("$protocol has one speech contract", 1, Regex("contract_version").findAll(body.toString()).count())
                    val content = JsonObject(body.filterKeys { it != "tools" }).toString()
                    assertFalse(content.contains("mimo-v2.5-tts"))
                    assertFalse(content.contains("contract_version"))
                    assertTrue(content.contains("User system instructions remain intact."))
                    assertTrue(content.contains("Message sent at: 2026-12-08T10:00:00+08:00"))
                    assertFalse(content.contains("rikka_time_reminder"))
                    assertTrue(content.contains("Read hello"))
                }
                assertEquals(2, requests.size)
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
    }
}
