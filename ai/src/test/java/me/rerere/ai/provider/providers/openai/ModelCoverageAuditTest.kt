package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.claude.ClaudeProvider
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.KeyRoulette
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class ModelCoverageAuditTest {
    private val windows = mapOf(
        "gpt-6.2-astra" to 1_050_000, "gpt-6.2-sol" to 1_050_000,
        "claude-opus-5-5" to 1_000_000, "claude-sonnet-5-5" to 1_000_000,
        "claude-haiku-5-5" to 1_000_000, "claude-fable-5-2" to 1_000_000, "claude-mythos-5-2" to 1_000_000,
        "gemini-4-neon" to 1_048_576, "gemini-4-argon" to 1_048_576,
        "gemini-4-carbon" to 1_048_576, "gemini-4-hydrogen" to 1_048_576,
        "gemini-3.6-flash" to 1_048_576, "gemini-3.1-flash-lite" to 1_048_576,
        "MiniMax-M4" to 1_000_000, "MiniMax-M3.1-Flash" to 1_000_000, "MiniMax-M3" to 1_000_000,
        "deepseek-flash" to 1_048_576, "deepseek-v4-pro" to 1_048_576,
        "qwen4-max" to 1_000_000, "qwen3.8-max" to 1_000_000, "qwen3.8-flash" to 1_000_000,
        "hy4" to 1_000_000, "hy4-flash" to 1_000_000, "hy3" to 256_000,
        "mimo-v2.6-pro" to 1_000_000, "mimo-v2.6-flash" to 1_000_000, "mimo-v2.6-pro-ultraspeed" to 1_000_000,
        "glm-5.4" to 1_000_000, "glm-5.3" to 1_000_000, "glm-5.3-flash" to 1_000_000, "glm-5.2" to 1_000_000,
        "kimi-k3" to 1_048_576, "kimi-k3.1-pro" to 1_048_576, "kimi-k3.1-pro-highspeed" to 1_048_576,
        "grok-4.7" to 500_000, "grok-4.3" to 1_000_000,
        "step-5" to 1_000_000, "step-5-preview" to 1_000_000, "step-3.7-flash" to 256_000, "step-3.5-flash" to 256_000,
        "doubao-seed-2-1-pro-260628" to 256_000, "doubao-seed-2-0-mini-260428" to 256_000,
    )

    @Test fun `official chat catalog has detected capabilities usable pages and bounded contexts`() {
        for ((id, expected) in windows) {
            val model = Model(modelId = id).withDetectedCapabilities()
            assertEquals(id, expected, inferContextWindowTokens(id))
            assertEquals(id, expected, model.contextWindowTokens)
            assertNotNull(id, model.resolveParameterFamily(ProviderSetting.OpenAI()))
            assertTrue(id, model.supportsFunctionCalling())
            val metadata = buildJsonObject { put("context_window", 48_000) }
            assertEquals(id, 48_000, metadata.contextWindowTokensOrNull(id, ModelDiscoveryProtocol.OPENAI))
        }
        assertEquals(32_768, inferContextWindowTokens("Qwen/Qwen2.5-7B-Instruct"))
        assertNull(inferContextWindowTokens("my-deployment-unknown"))
        assertTrue(resolveDeepSeekModelParameterSupport("deepseek-v4.1-flash-1017").supportsVision)
        assertFalse(resolveDeepSeekModelParameterSupport("deepseek-v4-pro-0813").supportsVision)
    }

    private fun chat(model: Model, base: String, options: OpenAIGenerationOptions = OpenAIGenerationOptions(),
        stream: Boolean = true, level: ReasoningLevel = ReasoningLevel.OFF, maxTokens: Int? = null): JsonObject {
        val method = ChatCompletionsAPI::class.java.getDeclaredMethod("buildChatCompletionRequest", List::class.java,
            TextGenerationParams::class.java, ProviderSetting.OpenAI::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        return method.invoke(ChatCompletionsAPI(OkHttpClient(), KeyRoulette.default()), listOf(UIMessage.user("hello")),
            TextGenerationParams(model.withDetectedCapabilities(), reasoningLevel = level, openAIOptions = options, maxTokens = maxTokens), ProviderSetting.OpenAI(baseUrl = base), stream) as JsonObject
    }

    @Test fun `GLM forced thinking cannot be disabled by stale choices on Chat Responses or Messages`() {
        for (id in listOf("glm-5.4", "glm-5.3", "glm-5.3-flash")) {
            val model = Model(modelId = id).withDetectedCapabilities()
            val provider = ProviderSetting.OpenAI(baseUrl = "https://api.z.ai/api/paas/v4", useResponseApi = true)
            assertFalse(ReasoningLevel.OFF in resolveReasoningLevelSupport(model, provider).levels)
            for (level in listOf(ReasoningLevel.OFF, ReasoningLevel.LOW, ReasoningLevel.MAX)) {
                val body = ResponseAPI(OkHttpClient()).buildRequestBody(provider, listOf(UIMessage.user("hello")),
                    TextGenerationParams(model, reasoningLevel = level), false)
                assertEquals(if (level == ReasoningLevel.MAX) "max" else "low", body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
            }
            val body = chat(model, provider.baseUrl, maxTokens = 1_000_000)
            assertEquals(131_072, body["max_tokens"]!!.jsonPrimitive.int)
            assertEquals("enabled", body["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            assertEquals("low", body["reasoning_effort"]!!.jsonPrimitive.content)
            val method = ClaudeProvider::class.java.getDeclaredMethod("buildMessageRequest", ProviderSetting.Claude::class.java,
                List::class.java, TextGenerationParams::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            val messages = method.invoke(ClaudeProvider(OkHttpClient()), ProviderSetting.Claude(baseUrl = "https://api.z.ai/api/anthropic"),
                listOf(UIMessage.user("hello")), TextGenerationParams(model, reasoningLevel = ReasoningLevel.LOW), false) as JsonObject
            assertEquals("low", messages["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        }
    }

    @Test fun `GLM optional controls are native scoped and respect stream transport`() {
        val selected = OpenAIGenerationOptions(glmPreservedThinking = VendorOptionalToggle.ENABLED, glmToolStream = VendorOptionalToggle.ENABLED)
        val model = Model(modelId = "glm-5.4")
        val native = chat(model, "https://api.z.ai/api/paas/v4", selected)
        assertEquals(JsonPrimitive(false), native["thinking"]!!.jsonObject["clear_thinking"])
        assertEquals(JsonPrimitive(true), native["tool_stream"])
        assertFalse(chat(model, "https://api.z.ai/api/paas/v4", selected, stream = false).containsKey("tool_stream"))
        val relay = chat(model, "https://relay.example/v1", selected)
        assertFalse(relay.containsKey("tool_stream"))
        assertFalse(relay["thinking"]!!.jsonObject.containsKey("clear_thinking"))
        val restored = Json.decodeFromString<OpenAIGenerationOptions>(Json.encodeToString(selected))
        assertEquals(selected, restored)
    }

    @Test fun `Step uses documented effort ranges and Messages wire fields`() {
        for ((id, expected) in listOf("step-5" to "max", "step-5-preview" to "high", "step-3.7-flash" to "high", "step-3.5-flash-2603" to "high")) {
            val model = Model(modelId = id).withDetectedCapabilities()
            val body = chat(model, "https://api.stepfun.com/v1", level = ReasoningLevel.MAX)
            assertEquals(id, expected, body["reasoning_effort"]!!.jsonPrimitive.content)
            assertEquals("deepseek-style", body["reasoning_format"]!!.jsonPrimitive.content)
            val messages = buildJsonObject { put("thinking", buildJsonObject { put("type", "disabled") }) }
                .withModernVendorOptions(TextGenerationParams(model, reasoningLevel = ReasoningLevel.MAX), "anthropic")
            assertEquals(expected, messages["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
            assertFalse(messages.containsKey("thinking"))
        }
        assertNull(Model(modelId = "footstep-5").stepModelSupport())
        assertNull(Model(modelId = "step-50").stepModelSupport())
    }

    @Test fun `Grok 47 advertises configurable reasoning while omitting unsupported logprobs`() {
        val support = resolveGrokModelParameterSupport("xai/grok-4.7")
        assertTrue(support.supportsReasoningEffort); assertFalse(support.supportsDisableReasoning)
        assertEquals(ReasoningLevel.XHIGH, support.maximumReasoningEffort)
        assertFalse(support.supportsLogProbs)
        assertEquals(500_000, Model(modelId = "opaque", displayName = "Grok 4.7").withDetectedCapabilities().contextWindowTokens)
    }
}
