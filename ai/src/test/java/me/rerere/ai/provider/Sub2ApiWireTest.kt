package me.rerere.ai.provider

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.take
import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.provider.providers.openai.OpenAIProvider
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.StreamChunk
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class Sub2ApiWireTest {
    private val model = Model(modelId = "gemini-3.8-flash", abilities = listOf(ModelAbility.TOOL))
    private fun tool(name: String) = Tool(name = name, description = "test", parameters = { InputSchema.Obj(buildJsonObject {}) }, execute = { emptyList() })
    private fun wire(request: Request): JsonObject {
        val buffer = Buffer(); request.body!!.writeTo(buffer)
        return Json.parseToJsonElement(buffer.readUtf8()).jsonObject
    }

    @Test fun `auth and rate limit errors propagate without changing keys providers or duplicating requests`() = runBlocking {
        for (status in listOf(401, 403, 429)) {
            for (responses in listOf(false, true)) {
                val requests = mutableListOf<Request>()
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    requests += chain.request()
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("test failure")
                        .header("Retry-After", "60").body("""{"error":{"message":"test failure"}}"""
                            .toResponseBody("application/json".toMediaType())).build()
                }.build()
                try {
                    val api = OpenAIProvider(client)
                    val setting = ProviderSetting.OpenAI(baseUrl = "https://a.test/v1", apiKey = "only-key", gatewayType = GatewayType.SUB2API,
                        useResponseApi = responses)
                    repeat(2) { attempt ->
                        try {
                            api.generateText(setting, listOf(UIMessage.user("test")), TextGenerationParams(model = model, conversationKey = "same"))
                            fail("must report the error")
                        } catch (error: Exception) { assertEquals(status, error.providerStatusCode()) }
                        assertEquals(attempt + 1, requests.size)
                    }
                    assertTrue(requests.all { it.header("Authorization") == "Bearer only-key" && it.url.host == "a.test" })
                    assertEquals(requests[0].header("session_id"), requests[1].header("session_id"))
                } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
            }
        }
    }

    @Test fun `early stream cancellation leaves the single-key session unchanged`() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(("data: {\"id\":\"r1\",\"choices\":[{\"delta\":{\"content\":\"hello\"}}]}\n\n" +
                    "data: [DONE]\n\n").toResponseBody("text/event-stream".toMediaType())).build()
        }.build()
        try {
            val api = OpenAIProvider(client)
            val setting = ProviderSetting.OpenAI(baseUrl = "https://a.test/v1", apiKey = "only-key", gatewayType = GatewayType.SUB2API)
            repeat(2) {
                assertEquals(1, api.streamText(setting, listOf(UIMessage.user("test")),
                    TextGenerationParams(model = model, conversationKey = "same")).take(1).toList().size)
            }
            assertEquals(2, requests.size)
            assertEquals(requests[0].header("session_id"), requests[1].header("session_id"))
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `native provider switch preserves conversation text but isolates signatures across A B A`() = runBlocking {
        val bodies = mutableListOf<JsonObject>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            bodies += wire(chain.request())
            val signature = if (chain.request().header("x-goog-api-key") == "key-a") "signature-a" else "signature-b"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"candidates":[{"content":{"role":"model","parts":[{"text":"answer","thoughtSignature":"$signature"}]},"finishReason":"STOP"}]}"""
                    .toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val api = GoogleProvider(client)
            val a = ProviderSetting.Google(baseUrl = "https://a.test/v1beta", apiKey = "key-a", gatewayType = GatewayType.SUB2API)
            val b = a.copy(apiKey = "key-b")
            val params = TextGenerationParams(model = model, conversationKey = "same")
            val firstUser = UIMessage.user("first")
            val first = api.generateText(a, listOf(firstUser), params)
            val history = listOf(firstUser, first.message, UIMessage.user("second"))
            val second = api.generateText(b, history, params)
            api.generateText(a, history + second.message + UIMessage.user("third"), params)
            assertFalse(bodies[1].toString().contains("signature-a"))
            assertTrue(bodies[1].toString().contains("answer"))
            assertTrue(bodies[2].toString().contains("signature-a"))
            assertFalse(bodies[2].toString().contains("signature-b"))
            assertTrue(bodies.none { it.toString().contains("rikkahub_provider_scope") })
            assertTrue(first.message.parts.single().metadata.toString().contains("signature-a"))
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `Chat and Responses requests retain stable affinity and cached usage across turns`() = runBlocking {
        for (responses in listOf(false, true)) {
            val requests = mutableListOf<Request>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                requests += chain.request()
                val response = if (responses) """{"id":"r1","output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":"ok"}]}],"usage":{"input_tokens":5000,"output_tokens":1,"total_tokens":5001,"input_tokens_details":{"cached_tokens":4096}}}"""
                else """{"id":"r1","choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}],"usage":{"prompt_tokens":5000,"completion_tokens":1,"total_tokens":5001,"prompt_tokens_details":{"cached_tokens":4096}}}"""
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(response.toResponseBody("application/json".toMediaType())).build()
            }.build()
            try {
                val api = OpenAIProvider(client)
                val setting = ProviderSetting.OpenAI(baseUrl = "https://a.test/v1", apiKey = "configured-key", gatewayType = GatewayType.SUB2API, useResponseApi = responses)
                val params = TextGenerationParams(model = model, conversationKey = "same", tools = listOf(tool("z"), tool("a")))
                val first = api.generateText(setting, listOf(UIMessage.system("time first"), UIMessage.user("first")), params)
                val second = api.generateText(setting, listOf(UIMessage.system("time changed"), UIMessage.user("second")), params.copy(requestId = "new", tools = params.tools.reversed()))
                assertEquals(4096, first.usage?.cachedTokens)
                assertEquals(4096, second.usage?.cachedTokens)
                assertEquals(requests[0].header("Authorization"), requests[1].header("Authorization"))
                assertEquals("Bearer configured-key", requests[0].header("Authorization"))
                assertEquals(requests[0].header("session_id"), requests[1].header("session_id"))
                assertEquals(wire(requests[0])["prompt_cache_key"], wire(requests[1])["prompt_cache_key"])
                assertEquals(wire(requests[0])["tools"], wire(requests[1])["tools"])
                assertNotNull(wire(requests[0])["tools"])
                val trace = requests[1].tag(ProviderRequestDiagnostics::class.java)!!.parameters
                assertEquals("sub2api", trace["gateway"])
                assertFalse(trace.toString().contains("time changed"))
                assertNotEquals(requests[0].tag(ProviderRequestDiagnostics::class.java)!!.parameters["cache.system.sha256"], trace["cache.system.sha256"])
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
    }

    @Test fun `native Gemini remains native and returns upstream cache statistics`() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"candidates":[{"content":{"role":"model","parts":[{"text":"ok"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":5000,"candidatesTokenCount":1,"totalTokenCount":5001,"cachedContentTokenCount":4096}}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val api = GoogleProvider(client)
            val setting = ProviderSetting.Google(baseUrl = "https://a.test/v1beta", apiKey = "configured-key", gatewayType = GatewayType.SUB2API)
            val params = TextGenerationParams(model = model, conversationKey = "same")
            repeat(2) {
                val result = api.generateText(setting, listOf(UIMessage.user("test")), params.copy(requestId = "$it"))
                assertEquals(4096, result.usage?.cachedTokens)
            }
            assertEquals(requests[0].header("x-goog-api-key"), requests[1].header("x-goog-api-key"))
            assertEquals("configured-key", requests[0].header("x-goog-api-key"))
            requests.forEach {
                assertNull(wire(it)["prompt_cache_key"])
                assertNull(it.header("session_id"))
                assertTrue(it.url.encodedPath.endsWith(":generateContent"))
            }
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `Chat stream includes usage and preserves Sub2API cache reads`() = runBlocking {
        var body: JsonObject? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            body = wire(chain.request())
            val data = "data: {\"id\":\"r1\",\"choices\":[],\"usage\":{\"prompt_tokens\":5000,\"completion_tokens\":1,\"total_tokens\":5001,\"prompt_tokens_details\":{\"cached_tokens\":4096}}}\n\ndata: [DONE]\n\n"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(data.toResponseBody("text/event-stream".toMediaType())).build()
        }.build()
        try {
            val chunks = OpenAIProvider(client).streamText(ProviderSetting.OpenAI(baseUrl = "https://a.test/v1", apiKey = "a", gatewayType = GatewayType.SUB2API),
                listOf(UIMessage.user("test")), TextGenerationParams(model = model, conversationKey = "test")).toList()
            assertEquals(JsonPrimitive(true), body!!["stream_options"]!!.jsonObject["include_usage"])
            assertEquals(4096, chunks.filterIsInstance<StreamChunk.Usage>().last().usage.cachedTokens)
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }
}
