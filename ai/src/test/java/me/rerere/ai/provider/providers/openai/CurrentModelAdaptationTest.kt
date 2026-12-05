package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.*
import me.rerere.ai.core.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.claude.*
import me.rerere.ai.provider.providers.google.*
import me.rerere.ai.ui.*
import me.rerere.ai.util.KeyRoulette
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class CurrentModelAdaptationTest {
    private val client = OkHttpClient()
    private val relay = ProviderSetting.OpenAI(baseUrl = "https://relay.example/v1")
    private val minimax = ProviderSetting.OpenAI(baseUrl = "https://api.minimax.io/v1", useResponseApi = true)
    private val tokenhub = ProviderSetting.OpenAI(baseUrl = "https://tokenhub-intl.tencentcloudmaas.com/v1")
    private val qwen = ProviderSetting.OpenAI(baseUrl = "https://workspace.cn-beijing.maas.aliyuncs.com/compatible-mode/v1", useResponseApi = true)
    private val tool = Tool("lookup", "Look up a fact", parameters = { InputSchema.Obj(JsonObject(emptyMap())) }, execute = { emptyList() })
    private val chatMethod = ChatCompletionsAPI::class.java.getDeclaredMethod("buildChatCompletionRequest", List::class.java,
        TextGenerationParams::class.java, ProviderSetting.OpenAI::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
    private val claudeMethod = ClaudeProvider::class.java.getDeclaredMethod("buildMessageRequest", ProviderSetting.Claude::class.java,
        List::class.java, TextGenerationParams::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
    private fun chat(params: TextGenerationParams, setting: ProviderSetting.OpenAI = relay,
        messages: List<UIMessage> = listOf(UIMessage.user("hello"))) = chatMethod.invoke(
        ChatCompletionsAPI(client, KeyRoulette.default()), messages, params, setting, true) as JsonObject
    private fun responses(params: TextGenerationParams, setting: ProviderSetting.OpenAI = relay) =
        ResponseAPI(client).buildRequestBody(setting, listOf(UIMessage.user("hello")), params, true)
    private fun claude(params: TextGenerationParams, base: String = "https://api.anthropic.com/v1",
        messages: List<UIMessage> = listOf(UIMessage.user("hello"))) = claudeMethod.invoke(
        ClaudeProvider(client), ProviderSetting.Claude(baseUrl = base), messages, params, false) as JsonObject
    private fun detected(name: String) = Model(modelId = "opaque-42", displayName = name).withDetectedCapabilities()

    @Test fun `new models infer modalities context and reasoning from display names without changing wire IDs`() {
        for (name in listOf("Gemini 4 Neon", "MiniMax M4", "MiniMaxM4", "Claude Haiku 5.5", "千问4 Max", "混元 Hy4 Flash")) {
            val model = detected(name)
            assertEquals(name, "opaque-42", model.modelId)
            assertTrue(name, model.supportsFunctionCalling())
            assertTrue(name, model.supportsReasoningCapability())
            assertTrue(name, Modality.IMAGE in model.inputModalities)
            assertNotNull(name, model.contextWindowTokens)
            assertEquals(name, "opaque-42", chat(TextGenerationParams(model))["model"]!!.jsonPrimitive.content)
        }
        assertTrue(resolveMediaInputSupport(detected("Gemini 4 Neon"), ProviderSetting.Google()).audio)
        assertTrue(Modality.VIDEO in detected("MiniMax M4").inputModalities)
        assertFalse(Modality.IMAGE in Model(modelId = "hy4-preview").withDetectedCapabilities().inputModalities)
        assertEquals(256_000, inferContextWindowTokens("hy3"))
        for (id in listOf("shy4", "hy40", "hy4-custom", "custom-minimaxm4"))
            assertNull(id, Model(modelId = id).hunyuanModel())
    }

    @Test fun `Neon native requests default high and retain only valid thinking controls`() {
        val method = GoogleProvider::class.java.getDeclaredMethod("buildCompletionRequestBody", List::class.java,
            TextGenerationParams::class.java).apply { isAccessible = true }
        for (level in listOf(ReasoningLevel.AUTO, ReasoningLevel.XHIGH, ReasoningLevel.OFF)) {
            val model = detected("Gemini 4 Neon")
            val params = TextGenerationParams(model, reasoningLevel = level, temperature = .2f,
                customBody = listOf(CustomBody("cachedContent", JsonPrimitive("old")), CustomBody("generationConfig", buildJsonObject {
                    put("temperature", .5); put("topK", 20)
                    put("thinkingConfig", buildJsonObject { put("thinkingBudget", 2000); put("thinkingLevel", if (level == ReasoningLevel.XHIGH) "xhigh" else "minimal") })
                })))
            val body = method.invoke(GoogleProvider(client), listOf(UIMessage.user("hello")), params) as JsonObject
            val config = body["generationConfig"]!!.jsonObject
            assertEquals(if (level == ReasoningLevel.XHIGH) "xhigh" else "high", config["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!.jsonPrimitive.content)
            assertFalse("thinkingBudget" in config["thinkingConfig"]!!.jsonObject)
            assertFalse("temperature" in config); assertFalse("topK" in config); assertFalse("cachedContent" in body)
        }
    }

    @Test fun `Neon compatible requests normalize both protocols and do not expose unsupported levels`() {
        for (response in listOf(false, true)) {
            val model = detected("Gemini 4 Neon")
            val params = TextGenerationParams(model, reasoningLevel = ReasoningLevel.XHIGH, temperature = .3f)
            val body = if (response) responses(params) else chat(params)
            val effort = if (response) body["reasoning"]!!.jsonObject["effort"] else body["reasoning_effort"]
            assertEquals("xhigh", effort!!.jsonPrimitive.content)
            assertFalse("temperature" in body)
            assertFalse(ReasoningLevel.OFF in resolveReasoningLevelSupport(model, relay.copy(useResponseApi = response)).levels)
        }
    }

    @Test fun `M4 always thinks with all five efforts and caps output in three protocols`() {
        val model = detected("MiniMax M4")
        for ((level, effort) in listOf(ReasoningLevel.AUTO to "max", ReasoningLevel.OFF to "low", ReasoningLevel.MEDIUM to "medium", ReasoningLevel.XHIGH to "xhigh")) {
            val params = TextGenerationParams(model, reasoningLevel = level, maxTokens = 800_000,
                miniMaxOptions = MiniMaxGenerationOptions(thinking = MiniMaxThinking.DISABLED, reasoningSplit = false),
                customBody = listOf(CustomBody("temperature", JsonPrimitive(.2)), CustomBody("service_tier", JsonPrimitive("priority"))))
            for ((protocol, body) in listOf("chat" to chat(params, minimax), "responses" to responses(params, minimax),
                "anthropic" to claude(params, "https://api.minimax.io/anthropic"))) {
                assertEquals("opaque-42", body["model"]!!.jsonPrimitive.content)
                assertFalse("temperature" in body); assertFalse("service_tier" in body); assertFalse("reasoning_split" in body)
                val actual = when (protocol) {
                    "chat" -> body["reasoning_effort"]
                    "responses" -> body["reasoning"]!!.jsonObject["effort"]
                    else -> body["output_config"]!!.jsonObject["effort"]
                }
                assertEquals(effort, actual!!.jsonPrimitive.content)
                val limit = when (protocol) { "chat" -> "max_completion_tokens"; "responses" -> "max_output_tokens"; else -> "max_tokens" }
                assertEquals(262_144, body[limit]!!.jsonPrimitive.int)
                if (protocol == "anthropic") assertEquals("adaptive", body["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            }
        }
        assertEquals(listOf(ReasoningLevel.AUTO, ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH, ReasoningLevel.XHIGH, ReasoningLevel.MAX),
            resolveReasoningLevelSupport(model, minimax).levels)
    }

    @Test fun `M4 Responses removes unsupported stateful fields after custom overrides`() {
        val params = TextGenerationParams(detected("MiniMax M4"), reasoningLevel = ReasoningLevel.AUTO, customBody = listOf(
            CustomBody("store", JsonPrimitive(true)), CustomBody("previous_response_id", JsonPrimitive("resp-old")),
            CustomBody("parallel_tool_calls", JsonPrimitive(true)), CustomBody("truncation", JsonPrimitive("auto")),
            CustomBody("reasoning", buildJsonObject { put("effort", "none"); put("summary", "auto") })))
        val body = responses(params, minimax)
        assertFalse(body.keys.any { it in setOf("store", "previous_response_id", "parallel_tool_calls", "truncation") })
        assertEquals(setOf("effort"), body["reasoning"]!!.jsonObject.keys)
        assertEquals("max", body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
    }

    @Test fun `Haiku55 removes obsolete options supports forced tools and replaces prefill with a user continuation`() {
        val model = detected("Claude Haiku 5.5")
        val params = TextGenerationParams(model, reasoningLevel = ReasoningLevel.MAX, tools = listOf(tool), maxTokens = 200_000,
            claudeOptions = ClaudeGenerationOptions(toolChoice = ClaudeToolChoice.ANY), customBody = listOf(
                CustomBody("thinking", buildJsonObject { put("type", "enabled"); put("budget_tokens", 2000) }),
                CustomBody("temperature", JsonPrimitive(.2)), CustomBody("top_k", JsonPrimitive(20)), CustomBody("service_tier", JsonPrimitive("priority"))))
        val body = claude(params, messages = listOf(UIMessage.user("hello"), UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("Partial")))))
        assertEquals("adaptive", body["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse("budget_tokens" in body["thinking"]!!.jsonObject)
        assertEquals("max", body["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertEquals("any", body["tool_choice"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse(body.keys.any { it in setOf("temperature", "top_k", "service_tier") })
        assertEquals(128_000, body["max_tokens"]!!.jsonPrimitive.int)
        val history = body["messages"]!!.jsonArray
        assertEquals("assistant", history[history.lastIndex - 1].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", history.last().jsonObject["role"]!!.jsonPrimitive.content)
        assertFalse(resolveClaudeModelParameterSupport(model.parameterModelId()).supportsServiceTier)
    }

    @Test fun `Haiku55 preserves disabled at high but repairs disabled with xhigh and max`() {
        for (level in listOf(ReasoningLevel.HIGH, ReasoningLevel.XHIGH, ReasoningLevel.MAX)) {
            val body = claude(TextGenerationParams(detected("Claude Haiku 5.5"), reasoningLevel = level,
                customBody = listOf(CustomBody("thinking", buildJsonObject { put("type", "disabled") }))))
            assertEquals(if (level == ReasoningLevel.HIGH) "disabled" else "adaptive", body["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        }
        for (response in listOf(false, true)) {
            val params = TextGenerationParams(detected("Claude Haiku 5.5"), reasoningLevel = ReasoningLevel.XHIGH, maxTokens = 200_000,
                customBody = listOf(CustomBody("top_p", JsonPrimitive(.2))))
            val body = if (response) responses(params) else chat(params)
            assertFalse("top_p" in body)
            assertEquals("xhigh", (if (response) body["reasoning"]!!.jsonObject["effort"] else body["reasoning_effort"])!!.jsonPrimitive.content)
        }
    }

    @Test fun `Qwen4 Responses normalizes efforts with none taking precedence over enable thinking`() {
        for ((input, expected) in listOf("minimal" to "low", "medium" to "high", "max" to "xhigh", "none" to "none")) {
            val params = TextGenerationParams(detected("Qwen 4 Max"), maxTokens = 800_000, customBody = listOf(
                CustomBody("enable_thinking", JsonPrimitive(true)), CustomBody("thinking_budget", JsonPrimitive(4000)),
                CustomBody("reasoning", buildJsonObject { put("effort", input); put("summary", "auto") })))
            val body = responses(params, qwen)
            assertEquals(expected, body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
            assertFalse("thinking_budget" in body); assertFalse("enable_thinking" in body)
            assertEquals(if (input == "none") 131_072 else 262_144, body["max_output_tokens"]!!.jsonPrimitive.int)
            assertEquals("auto", body["reasoning"]!!.jsonObject["summary"]!!.jsonPrimitive.content)
        }
        assertTrue(isQwen4Max("qwen4-max-preview"))
        val body = chat(TextGenerationParams(Model(modelId = "qwen4-max-preview").withDetectedCapabilities()), qwen)
        assertEquals("qwen4-max-preview", body["model"]!!.jsonPrimitive.content)
    }

    @Test fun `Hunyuan uses per model effort values and keeps old endpoint and relays untouched`() {
        for ((id, disabled) in listOf("hy4" to "no_think", "hy4-flash" to "no_think", "hy4-preview" to "none", "hy3" to "none")) {
            val model = Model(modelId = id).withDetectedCapabilities()
            val body = chat(TextGenerationParams(model, reasoningLevel = ReasoningLevel.OFF, maxTokens = 300_000), tokenhub)
            assertEquals(disabled, body["reasoning_effort"]!!.jsonPrimitive.content)
            assertEquals(if (id == "hy3") 128_000 else 64_000, body["max_tokens"]!!.jsonPrimitive.int)
        }
        val params = TextGenerationParams(detected("混元 Hy4"), reasoningLevel = ReasoningLevel.LOW,
            customBody = listOf(CustomBody("reasoning_effort", JsonPrimitive("low"))))
        assertEquals("high", chat(params, tokenhub)["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("low", chat(params, relay)["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("low", chat(params, tokenhub.copy(baseUrl = "https://api.hunyuan.cloud.tencent.com/v1"))["reasoning_effort"]!!.jsonPrimitive.content)
        assertFalse(isTencentTokenHub("https://tokenhub-intl.tencentcloudmaas.com.evil.example/v1"))
    }

    @Test fun `Hy3 tools raise low effort and TokenHub replays unsigned reasoning even with history switch off`() {
        val model = Model(modelId = "hy3").withDetectedCapabilities()
        val params = TextGenerationParams(model, reasoningLevel = ReasoningLevel.LOW, tools = listOf(tool))
        assertEquals("high", chat(params, tokenhub)["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("low", chat(params.copy(tools = emptyList()), tokenhub)["reasoning_effort"]!!.jsonPrimitive.content)
        val history = listOf(UIMessage.user("question"), UIMessage(role = MessageRole.ASSISTANT,
            parts = listOf(UIMessagePart.Reasoning("original reasoning"), UIMessagePart.Text("answer"))), UIMessage.user("next"))
        val body = chat(params, tokenhub.copy(includeHistoryReasoning = false), history)
        assertEquals("original reasoning", body["messages"]!!.jsonArray[1].jsonObject["reasoning_content"]!!.jsonPrimitive.content)
        val response = responses(params, tokenhub.copy(useResponseApi = true))
        assertEquals("high", response["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        val messages = claude(params, tokenhub.baseUrl)
        assertEquals("high", messages["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertFalse("reasoning_effort" in messages)
    }
}
