package me.rerere.ai.provider.providers.openai

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.ui.*
import me.rerere.ai.util.KeyRoulette
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class DeepSeekExperimentalOptionsTest {
    private val official = ProviderSetting.OpenAI(baseUrl = "https://api.deepseek.com/v1")
    private val model = Model(modelId = "deployment", displayName = "DeepSeek Flash").withDetectedCapabilities()
    private val user = listOf(UIMessage.user("return json"))
    private fun params(options: DeepSeekGenerationOptions = DeepSeekGenerationOptions()) = TextGenerationParams(
        model, deepSeekOptions = options, reasoningLevel = ReasoningLevel.HIGH)
    private fun chat(params: TextGenerationParams, setting: ProviderSetting.OpenAI = official, messages: List<UIMessage> = user): JsonObject {
        val method = ChatCompletionsAPI::class.java.getDeclaredMethod("buildChatCompletionRequest", List::class.java,
            TextGenerationParams::class.java, ProviderSetting.OpenAI::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        return method.invoke(ChatCompletionsAPI(OkHttpClient(), KeyRoulette.default()), messages, params, setting, false) as JsonObject
    }
    private fun schema(raw: String) = Json.parseToJsonElement(raw).jsonObject
    private fun tool(name: String, properties: String, required: List<String>?) = Tool(name, "Test", parameters = {
        InputSchema.Obj(schema(properties), required)
    }, execute = { emptyList() })

    @Test fun `Beta changes only official default chat routes and keeps model deployment IDs`() {
        val p = params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.PREFIX, assistantPrefix = "Answer:"))
        for (base in listOf("https://api.deepseek.com", "https://api.deepseek.com/v1", "https://api.deepseek.com/beta/")) {
            val setting = official.copy(baseUrl = base)
            assertEquals("https://api.deepseek.com/beta/chat/completions", setting.deepSeekCompletionUrl(p))
            assertEquals("deployment", chat(p, setting)["model"]!!.jsonPrimitive.content)
        }
        for (base in listOf("https://api.deepseek.com.evil.test/v1", "https://relay.test/v1")) {
            val setting = official.copy(baseUrl = base)
            assertEquals("$base/chat/completions", setting.deepSeekCompletionUrl(p))
            assertFalse(chat(p, setting)["messages"]!!.jsonArray.last().jsonObject.containsKey("prefix"))
        }
        assertEquals("https://api.deepseek.com/v1/chat/completions", official.deepSeekCompletionUrl(params()))
        assertThrows(IllegalArgumentException::class.java) { official.copy(chatCompletionsPath = "/custom").deepSeekCompletionUrl(p) }
    }

    @Test fun `prefix creates only final assistant entry and thinking prefix follows actual mode`() {
        val options = DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.PREFIX,
            assistantPrefix = "```python\n", reasoningPrefix = "Plan:")
        val original = user + UIMessage.assistant("history") + UIMessage.user("write code")
        val enabled = chat(params(options), messages = original)["messages"]!!.jsonArray
        assertEquals(original.size + 1, enabled.size)
        assertEquals("history", enabled[1].jsonObject["content"]!!.jsonPrimitive.content)
        assertFalse(enabled[1].jsonObject.containsKey("prefix"))
        assertEquals("Plan:", enabled.last().jsonObject["reasoning_content"]!!.jsonPrimitive.content)
        assertEquals("```python\n", enabled.last().jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals(JsonPrimitive(true), enabled.last().jsonObject["prefix"])
        val off = chat(params(options).copy(reasoningLevel = ReasoningLevel.OFF))["messages"]!!.jsonArray.last().jsonObject
        assertFalse(off.containsKey("reasoning_content"))
        assertEquals(3, original.size)
    }

    @Test fun `existing assistant is reused and pending tool calls cannot become prefills`() {
        val p = params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.PREFIX, assistantPrefix = "do not replace"))
        val result = chat(p, messages = user + UIMessage.assistant("original"))["messages"]!!.jsonArray
        assertEquals(2, result.size)
        assertEquals("original", result.last().jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("", official.deepSeekDisplayPrefix(p, user + UIMessage.assistant("original")))
        val custom = p.copy(customBody = listOf(CustomBody("messages", buildJsonArray {
            add(buildJsonObject { put("role", "user"); put("content", "custom user") })
            add(buildJsonObject { put("role", "assistant"); put("content", "custom prefix") })
        })))
        assertEquals("", official.deepSeekDisplayPrefix(custom, user, chat(custom)))
        val pending = schema("""{"messages":[{"role":"assistant","content":"","tool_calls":[{"id":"a"}]}]}""")
        assertThrows(IllegalArgumentException::class.java) { pending.withDeepSeekExperimentalOptions(official, p) }
    }

    @Test fun `strict closes required schemas without modifying source or property names`() {
        val function = tool("lookup", """{"items":{"type":"string"},"value":{"type":"integer","minimum":1}}""", listOf("items", "value"))
        val p = params(DeepSeekGenerationOptions(strictToolCalls = true)).copy(tools = listOf(function))
        val result = chat(p)["tools"]!!.jsonArray.single().jsonObject["function"]!!.jsonObject
        assertEquals(JsonPrimitive(true), result["strict"])
        val shape = result["parameters"]!!.jsonObject
        assertEquals(JsonPrimitive(false), shape["additionalProperties"])
        assertEquals(setOf("items", "value"), shape["required"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertEquals(JsonPrimitive("string"), shape["properties"]!!.jsonObject["items"]!!.jsonObject["type"])
        assertFalse(function.wireParameters().containsKey("additionalProperties"))
    }

    @Test fun `optional fields unsupported constraints and maps cause whole strict set to fall back`() {
        val valid = tool("valid", """{"name":{"type":"string"}}""", listOf("name"))
        val invalid = listOf(
            tool("optional", """{"optional":{"type":"string"}}""", emptyList()),
            tool("constrained", """{"name":{"type":"string","minLength":1}}""", listOf("name")),
            tool("array", """{"names":{"type":"array","items":{"type":"string"},"maxItems":3}}""", listOf("names")),
            tool("map", """{"map":{"type":"object","additionalProperties":{"type":"string"}}}""", listOf("map")))
        invalid.forEach { bad ->
            val functions = chat(params(DeepSeekGenerationOptions(strictToolCalls = true)).copy(tools = listOf(valid, bad)))["tools"]!!.jsonArray
            assertTrue(bad.name, functions.none { it.jsonObject["function"]!!.jsonObject.containsKey("strict") })
            assertEquals(bad.wireParameters(), functions.last().jsonObject["function"]!!.jsonObject["parameters"])
        }
    }

    @Test fun `strict schema handles nested definitions and refuses dangling references`() {
        val valid = schema("""{"type":"object","properties":{"items":{"type":"array","items":{"${'$'}ref":"#/${'$'}def/item"}}},"required":["items"],"${'$'}def":{"item":{"type":"object","properties":{"name":{"type":"string"}},"required":["name"]}}}""")
        val result = valid.deepSeekStrictSchema()!!
        assertEquals(JsonPrimitive(false), result["${'$'}def"]!!.jsonObject["item"]!!.jsonObject["additionalProperties"])
        assertNull(schema("""{"type":"object","properties":{"x":{"${'$'}ref":"#/${'$'}def/missing"}},"required":["x"]}""").deepSeekStrictSchema())
    }

    @Test fun `Responses and other models ignore stored experimental options`() {
        val p = params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.PREFIX, assistantPrefix = "prefix", strictToolCalls = true))
        val responses = official.copy(useResponseApi = true)
        assertFalse(responses.usesDeepSeekBeta(p))
        val body = ResponseAPI(OkHttpClient()).buildRequestBody(responses, user, p, false)
        assertFalse(body.containsKey("suffix")); assertFalse(body.containsKey("prefix"))
        val unrelated = p.copy(model = Model(modelId = "gpt-5.6"))
        assertFalse(official.usesDeepSeekBeta(unrelated))
    }

    @Test fun `FIM uses latest user text only and filters chat fields after custom body merge`() {
        val p = params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM, fimSuffix = " return fib(n-1)", fimLogProbs = 3))
            .copy(customBody = listOf(CustomBody("messages", buildJsonArray {}), CustomBody("tools", buildJsonArray {}),
                CustomBody("stream", JsonPrimitive(false)), CustomBody("thinking", buildJsonObject { put("type", "enabled") })))
        val body = buildDeepSeekFimRequest(listOf(UIMessage.system("private system")) + user + UIMessage.assistant("history") + UIMessage.user("def fib(n):"), p, true)
        assertEquals("def fib(n):", body["prompt"]!!.jsonPrimitive.content)
        assertEquals(" return fib(n-1)", body["suffix"]!!.jsonPrimitive.content)
        assertEquals(JsonPrimitive(true), body["stream"])
        assertEquals(JsonPrimitive(3), body["logprobs"])
        assertTrue(body.keys.none { it in setOf("messages", "tools", "thinking", "reasoning", "response_format") })
        assertEquals("https://api.deepseek.com/beta/completions", official.deepSeekCompletionUrl(p))
    }

    @Test fun `FIM rejects conflicting echo unsupported model attachments and malformed values`() {
        val fim = DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM)
        for (options in listOf(fim.copy(fimEcho = true, fimSuffix = "suffix"), fim.copy(fimEcho = true, fimLogProbs = 0), fim.copy(fimLogProbs = 21)))
            assertThrows(IllegalArgumentException::class.java) { buildDeepSeekFimRequest(user, params(options), false) }
        assertThrows(IllegalArgumentException::class.java) { buildDeepSeekFimRequest(user, params(fim).copy(model = Model(modelId = "deepseek-reasoner")), false) }
        val image = UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("text"), UIMessagePart.Image("https://example.test/x.png")))
        assertThrows(IllegalArgumentException::class.java) { buildDeepSeekFimRequest(listOf(image), params(fim), false) }
        for (custom in listOf(CustomBody("temperature", JsonPrimitive("warm")), CustomBody("top_p", JsonPrimitive(0)), CustomBody("logprobs", JsonPrimitive(true))))
            assertThrows(IllegalArgumentException::class.java) { buildDeepSeekFimRequest(user, params(fim).copy(customBody = listOf(custom)), false) }
    }

    @Test fun `FIM resumes by extending the prompt without echoing the existing answer again`() {
        val original = listOf(UIMessage.user("def f():\n"))
        for (echo in listOf(false, true)) {
            val p = params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM, fimEcho = echo))
            val partial = if (echo) "def f():\n    return" else "    return"
            val body = buildDeepSeekFimRequest(original + UIMessage.assistant(partial), p, true)
            assertEquals("def f():\n    return", body["prompt"]!!.jsonPrimitive.content)
            assertEquals(JsonPrimitive(false), body["echo"])
        }
    }

    @Test fun `FIM truncated streams and HTTP failures remain errors`() {
        val decoder = ChatCompletionsStreamDecoder(fim = true)
        decoder.accept(SseEvent(data = """{"choices":[{"text":"partial","finish_reason":null}]}"""))
        assertThrows(java.io.EOFException::class.java) { decoder.onClosed() }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(429).message("Rate Limited")
                .body("""{"error":{"message":"rate limit"}}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        val failure = runBlocking { runCatching {
            ChatCompletionsAPI(client, KeyRoulette.default()).generateText(official, user,
                params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM)))
        }.exceptionOrNull() }
        assertNotNull(failure)
        assertTrue(failure!!.message.orEmpty().contains("429"))
    }

    @Test fun `FIM non streaming response preserves text usage and beta request route`() = runBlocking {
        var captured: Request? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            captured = chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"id":"fim-1","model":"deepseek-flash","choices":[{"text":"return 1","finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":4,"prompt_cache_hit_tokens":8,"total_tokens":16}}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        val result = ChatCompletionsAPI(client, KeyRoulette.default()).generateText(official, user,
            params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM)))
        assertEquals("return 1", result.message.toText())
        assertEquals(8, result.usage!!.cachedTokens)
        assertEquals("/beta/completions", captured!!.url.encodedPath)
        assertEquals("stop", result.finishReason)
    }

    @Test fun `FIM streams text completion chunks and usage through the existing cancellation path`() = runBlocking {
        val events = listOf(
            """{"id":"f","model":"deepseek-flash","choices":[{"text":"return","finish_reason":null}]}""",
            """{"id":"f","choices":[{"text":" 1","finish_reason":null}]}""",
            """{"id":"f","choices":[{"text":"","finish_reason":"stop"}],"usage":{"prompt_tokens":2,"completion_tokens":2,"total_tokens":4}}""", "[DONE]")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(events.joinToString("") { "data: $it\n\n" }.toResponseBody("text/event-stream".toMediaType())).build()
        }.build()
        val chunks = ChatCompletionsAPI(client, KeyRoulette.default()).streamText(official, user,
            params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM))).toList()
        assertEquals("return 1", chunks.filterIsInstance<StreamChunk.TextDelta>().joinToString("") { it.text })
        assertEquals(4, chunks.filterIsInstance<StreamChunk.Usage>().single().usage.totalTokens)
        assertEquals("stop", chunks.filterIsInstance<StreamChunk.Finish>().single().finishReason)
    }

    @Test fun `prefix decoder handles echoed prefix across packets without duplication`() {
        for (parts in listOf(listOf("rest"), listOf("Ans", "wer:", "rest"))) {
            val decoder = ChatCompletionsStreamDecoder(textPrefix = "Answer:")
            val chunks = parts.flatMap { part -> decoder.accept(SseEvent(data = buildJsonObject {
                put("id", "a"); putJsonArray("choices") { add(buildJsonObject {
                    putJsonObject("delta") { put("content", part) }
                }) }
            }.toString())).chunks } + decoder.accept(SseEvent(data = "[DONE]")).chunks
            assertEquals("Answer:rest", chunks.filterIsInstance<StreamChunk.TextDelta>().joinToString("") { it.text })
        }
    }

    @Test fun `prefix support does not regress array content from other providers`() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"id":"array","model":"magistral","choices":[{"message":{"role":"assistant","content":[{"type":"thinking","thinking":[{"text":"reason"}]}]},"finish_reason":"stop"}]}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        val result = ChatCompletionsAPI(client, KeyRoulette.default()).generateText(
            official.copy(baseUrl = "https://relay.test/v1"), user, TextGenerationParams(Model(modelId = "magistral")))
        assertEquals("reason", result.message.parts.filterIsInstance<UIMessagePart.Reasoning>().single().reasoning)
    }

    @Test fun `diagnostics record experimental switches without logging prefix text`() {
        val p = params(DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.PREFIX,
            assistantPrefix = "private answer", reasoningPrefix = "private reasoning"))
        val diagnostics = chat(p).openAIRequestDiagnostics(official, ProviderRequestOperation.TEXT_GENERATION, "chat_completions")
        assertEquals("true", diagnostics.parameters["deepseek.prefix"])
        assertEquals("configured", diagnostics.parameters["deepseek.reasoningPrefix"])
        assertFalse(diagnostics.parameters.values.any { it.contains("private") })
    }
}
