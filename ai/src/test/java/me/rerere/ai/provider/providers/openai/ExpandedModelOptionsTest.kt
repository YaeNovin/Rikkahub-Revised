package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.*
import me.rerere.ai.core.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.claude.*
import me.rerere.ai.provider.providers.google.*
import me.rerere.ai.ui.*
import me.rerere.ai.util.KeyRoulette
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class ExpandedModelOptionsTest {
    private val client = OkHttpClient()
    private val tool = Tool("lookup", "Look up a fact", parameters = { InputSchema.Obj(JsonObject(emptyMap())) }, execute = { emptyList() })
    private val relay = ProviderSetting.OpenAI(baseUrl = "https://relay.example/v1")
    private val tokenhub = ProviderSetting.OpenAI(baseUrl = "https://tokenhub-intl.tencentcloudmaas.com/v1")
    private val miniMax = ProviderSetting.OpenAI(baseUrl = "https://api.minimax.io/v1")
    private val user = listOf(UIMessage.user("hello"))
    private fun model(name: String) = Model(modelId = "opaque-42", displayName = name).withDetectedCapabilities()
    private fun chat(params: TextGenerationParams, provider: ProviderSetting.OpenAI = relay, messages: List<UIMessage> = user): JsonObject {
        val method = ChatCompletionsAPI::class.java.getDeclaredMethod("buildChatCompletionRequest", List::class.java,
            TextGenerationParams::class.java, ProviderSetting.OpenAI::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        return method.invoke(ChatCompletionsAPI(client, KeyRoulette.default()), messages, params, provider, false) as JsonObject
    }
    private fun claude(params: TextGenerationParams, baseUrl: String = "https://api.anthropic.com/v1", messages: List<UIMessage> = user): JsonObject {
        val method = ClaudeProvider::class.java.getDeclaredMethod("buildMessageRequest", ProviderSetting.Claude::class.java,
            List::class.java, TextGenerationParams::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        return method.invoke(ClaudeProvider(client), ProviderSetting.Claude(baseUrl = baseUrl), messages, params, false) as JsonObject
    }
    private fun google(params: TextGenerationParams, messages: List<UIMessage> = user): JsonObject {
        val method = GoogleProvider::class.java.getDeclaredMethod("buildCompletionRequestBody", List::class.java,
            TextGenerationParams::class.java).apply { isAccessible = true }
        return method.invoke(GoogleProvider(client), messages, params) as JsonObject
    }

    @Test fun `current Claude families keep valid thinking and reject forced tool choice after custom JSON`() {
        for (name in listOf("Claude Opus 5.5", "Claude Sonnet 5.5", "Claude Fable 5.2", "Claude Mythos 5.2")) {
            val selected = model(name)
            assertTrue(name, Modality.IMAGE in selected.inputModalities)
            assertTrue(name, selected.supportsFunctionCalling())
            assertEquals(1_000_000, selected.contextWindowTokens)
            val params = TextGenerationParams(selected, reasoningLevel = ReasoningLevel.HIGH, tools = listOf(tool), maxTokens = 300_000,
                customBody = listOf(CustomBody("thinking", buildJsonObject { put("type", "enabled"); put("budget_tokens", 8000) }),
                    CustomBody("tool_choice", buildJsonObject { put("type", "tool"); put("name", "lookup") }), CustomBody("temperature", JsonPrimitive(.4))))
            val body = claude(params)
            assertEquals("adaptive", body["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            assertFalse("budget_tokens" in body["thinking"]!!.jsonObject)
            assertEquals("auto", body["tool_choice"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            assertFalse("name" in body["tool_choice"]!!.jsonObject)
            assertEquals(128_000, body["max_tokens"]!!.jsonPrimitive.int)
            assertFalse("temperature" in body)
            assertEquals("opaque-42", body["model"]!!.jsonPrimitive.content)
        }
    }

    @Test fun `Sonnet55 maps off to between tools and excludes fields forbidden by that mode`() {
        val options = ClaudeGenerationOptions(thinkingMode = ClaudeThinkingMode.BETWEEN_TOOLS, prefixMismatch = ClaudePrefixMismatch.DROP_BLOCK)
        for (level in listOf(ReasoningLevel.OFF, ReasoningLevel.HIGH, ReasoningLevel.XHIGH, ReasoningLevel.MAX)) {
            val body = claude(TextGenerationParams(model("Claude Sonnet 5.5"), reasoningLevel = level, claudeOptions = options))
            val thinking = body["thinking"]!!.jsonObject
            assertEquals(if (level in setOf(ReasoningLevel.XHIGH, ReasoningLevel.MAX)) "adaptive" else "between_tools", thinking["type"]!!.jsonPrimitive.content)
            if (thinking["type"] == JsonPrimitive("between_tools")) assertEquals(setOf("type"), thinking.keys)
        }
        for (name in listOf("Claude Opus 5.5", "Claude Fable 5.2", "Claude Mythos 5.2")) {
            assertFalse(name, ReasoningLevel.OFF in resolveReasoningLevelSupport(model(name), ProviderSetting.Claude()).levels)
            assertEquals("adaptive", claude(TextGenerationParams(model(name), reasoningLevel = ReasoningLevel.OFF))["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
            assertNotEquals("none", chat(TextGenerationParams(model(name), reasoningLevel = ReasoningLevel.OFF))["reasoning_effort"]?.jsonPrimitive?.content)
        }
    }

    @Test fun `fast and binding options reach only eligible native models and keep existing beta headers`() {
        val params = TextGenerationParams(model("Claude Opus 5.5"), reasoningLevel = ReasoningLevel.HIGH,
            claudeOptions = ClaudeGenerationOptions(speed = ClaudeSpeed.FAST, prefixMismatch = ClaudePrefixMismatch.DROP_BLOCK))
        val body = claude(params)
        assertEquals("fast", body["speed"]!!.jsonPrimitive.content)
        assertEquals("drop_block", body["thinking"]!!.jsonObject["block_binding"]!!.jsonObject["prefix_mismatch_behavior"]!!.jsonPrimitive.content)
        val request = Request.Builder().url("https://api.anthropic.com/v1/messages").header("anthropic-beta", "existing-feature,existing-feature")
            .withClaudeModelHeaders(ProviderSetting.Claude(), body).build()
        assertEquals("existing-feature,thinking-binding-controls-2026-08-01", request.header("anthropic-beta"))
        val proxy = claude(params, "https://relay.example/v1")
        assertFalse("speed" in proxy)
        assertFalse("block_binding" in proxy["thinking"]!!.jsonObject)
        assertFalse("speed" in claude(params.copy(model = model("Claude Sonnet 5.5"))))
    }

    @Test fun `signature only Haiku thinking survives response parsing and request replay`() {
        val response = ClaudeProvider(client).parseMessage(buildJsonArray {
            add(buildJsonObject { put("type", "thinking"); put("thinking", ""); put("signature", "opaque-signature") })
            add(buildJsonObject { put("type", "text"); put("text", "answer") })
        })
        val body = claude(TextGenerationParams(model("Claude Haiku 5.5")), messages = listOf(UIMessage.user("one"), response, UIMessage.user("two")))
        val blocks = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertEquals("opaque-signature", blocks[0].jsonObject["signature"]!!.jsonPrimitive.content)
        assertEquals("", blocks[0].jsonObject["thinking"]!!.jsonPrimitive.content)
    }

    @Test fun `MiniMax media controls use each protocol source fields and preserve uploaded file references`() {
        val params = TextGenerationParams(model("MiniMax M4"), miniMaxOptions = MiniMaxGenerationOptions(
            mediaDetail = MiniMaxMediaDetail.HIGH, maxLongSidePixel = 1288, videoFps = .5f))
        val messages = listOf(UIMessage(role = MessageRole.USER, parts = listOf(
            UIMessagePart.Image("https://example.test/image.png"), UIMessagePart.Video("mm_file://uploaded-video"))))
        val body = chat(params, miniMax, messages)
        val parts = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals("high", parts[0].jsonObject["image_url"]!!.jsonObject["detail"]!!.jsonPrimitive.content)
        val video = parts[1].jsonObject["video_url"]!!.jsonObject
        assertEquals("mm_file://uploaded-video", video["url"]!!.jsonPrimitive.content)
        assertEquals(.5f, video["fps"]!!.jsonPrimitive.float)
        assertEquals(1288, video["max_long_side_pixel"]!!.jsonPrimitive.int)
        assertFalse("fps" in body)
        val anthropic = claude(params, "https://api.minimax.io/anthropic", messages)
        val source = anthropic["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray[1].jsonObject["source"]!!.jsonObject
        assertEquals(.5f, source["fps"]!!.jsonPrimitive.float)
        assertEquals("high", source["detail"]!!.jsonPrimitive.content)
    }

    @Test fun `MiniMax Responses settings activate M3 thinking and normalize Flash default effort`() {
        for ((name, options, expected) in listOf(
            Triple("MiniMax M3", MiniMaxGenerationOptions(thinking = MiniMaxThinking.ADAPTIVE), "high"),
            Triple("MiniMax M3", MiniMaxGenerationOptions(thinking = MiniMaxThinking.DISABLED), "none"),
            Triple("MiniMax M3.1 Flash", MiniMaxGenerationOptions(), "max"))) {
            val body = ResponseAPI(client).buildRequestBody(miniMax.copy(useResponseApi = true), user,
                TextGenerationParams(model(name), reasoningLevel = ReasoningLevel.AUTO, miniMaxOptions = options), false)
            assertEquals(expected, body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
            assertFalse("summary" in body["reasoning"]!!.jsonObject)
        }
        assertEquals(1_000_000, inferContextWindowTokens("MiniMax-M3"))
    }

    @Test fun `TokenHub preserved thinking and structured output follow the selected wire protocol`() {
        val params = TextGenerationParams(model("混元 Hy4"), reasoningLevel = ReasoningLevel.HIGH, tools = listOf(tool),
            hunyuanOptions = HunyuanGenerationOptions(preservedThinking = HunyuanToggle.DISABLED, toolChoice = HunyuanToolChoice.NONE,
                responseFormat = HunyuanResponseFormat.JSON_SCHEMA, responseJsonSchema = """{"type":"object","properties":{"answer":{"type":"string"}}}"""))
        val body = chat(params, tokenhub)
        assertFalse(body["preserved_thinking"]!!.jsonPrimitive.boolean)
        assertEquals("none", body["tool_choice"]!!.jsonPrimitive.content)
        assertEquals("json_schema", body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val response = ResponseAPI(client).buildRequestBody(tokenhub.copy(useResponseApi = true), user, params, false)
        assertFalse(response["reasoning"]!!.jsonObject["preserved_thinking"]!!.jsonPrimitive.boolean)
        assertFalse("preserved_thinking" in response)
        assertEquals("json_schema", response["text"]!!.jsonObject["format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val messages = claude(params, tokenhub.baseUrl)
        assertFalse("preserved_thinking" in messages)
        assertEquals("json_schema", messages["output_config"]!!.jsonObject["format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val headers = Request.Builder().url(tokenhub.baseUrl).withHunyuanHeaders(tokenhub.baseUrl, params).build()
        assertEquals("false", headers.header("HY-Preserved-Thinking"))
        assertFalse("preserved_thinking" in chat(params, relay))
    }

    @Test fun `HyMT2 and HyMT3 remain text translation models with separate output cap`() {
        for (id in listOf("hy-mt2-pro", "hy-mt2-plus", "hy-mt2-lite", "hy-mt3-pro", "hy-mt3-plus", "hy-mt3-lite")) {
            val selected = Model(modelId = id).withDetectedCapabilities()
            assertEquals(id, ModelParameterFamily.HUNYUAN, selected.inferParameterFamily())
            assertEquals(8_000, selected.contextWindowTokens)
            assertFalse(selected.supportsFunctionCalling()); assertFalse(selected.supportsReasoningCapability())
            val body = chat(TextGenerationParams(selected, maxTokens = 9000, tools = listOf(tool)), tokenhub)
            assertEquals(4000, body["max_tokens"]!!.jsonPrimitive.int)
            assertFalse(body.keys.any { it in setOf("tools", "thinking", "reasoning", "reasoning_effort") })
        }
    }

    @Test fun `stable Gemini Flash uses minimal thinking removes legacy sampling and avoids assistant prefill`() {
        for (id in listOf("vendor/gemini-3.6-flash", "google:gemini-3.5-flash-lite")) {
            val body = google(TextGenerationParams(Model(modelId = id).withDetectedCapabilities(), temperature = .3f))
            assertFalse(id, "temperature" in body["generationConfig"]!!.jsonObject)
        }
        for (name in listOf("Gemini 3.6 Flash", "Gemini 3.5 Flash Lite", "Gemini 3.1 Flash Lite")) {
            val selected = model(name)
            assertTrue(Modality.VIDEO in selected.inputModalities)
            val params = TextGenerationParams(selected, reasoningLevel = ReasoningLevel.MINIMAL,
                customBody = if (name.contains("3.1")) emptyList() else listOf(CustomBody("generationConfig", buildJsonObject {
                    put("temperature", .3); put("topP", .8); put("candidateCount", 2); put("maxOutputTokens", 100_000)
                    put("thinkingConfig", buildJsonObject { put("thinkingLevel", "minimal"); put("thinkingBudget", 1024) })
                })))
            val body = google(params, user + UIMessage.assistant("partial"))
            val config = body["generationConfig"]!!.jsonObject
            assertEquals("minimal", config["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!.jsonPrimitive.content)
            if (!name.contains("3.1")) {
                assertFalse(config.keys.any { it in setOf("temperature", "topP", "candidateCount") })
                assertFalse("thinkingBudget" in config["thinkingConfig"]!!.jsonObject)
                assertEquals("user", body["contents"]!!.jsonArray.last().jsonObject["role"]!!.jsonPrimitive.content)
                assertEquals(65_536, config["maxOutputTokens"]!!.jsonPrimitive.int)
            }
            val interaction = buildGoogleInteractionsRequest(user, params.copy(customBody = emptyList()), false) { null }
            assertEquals("minimal", interaction["generation_config"]!!.jsonObject["thinking_level"]!!.jsonPrimitive.content)
        }
    }

    @Test fun `Gemini function whitelist only includes available names and fails closed if none match`() {
        val params = TextGenerationParams(model("Gemini 4 Neon"), tools = listOf(tool),
            geminiOptions = GeminiGenerationOptions(toolChoice = GeminiToolChoice.ANY, allowedFunctionNames = listOf("lookup", "lookup", "absent")))
        val config = google(params)["toolConfig"]!!.jsonObject["functionCallingConfig"]!!.jsonObject
        assertEquals(listOf(JsonPrimitive("lookup")), config["allowedFunctionNames"]!!.jsonArray.toList())
        val empty = google(params.copy(geminiOptions = params.geminiOptions.copy(allowedFunctionNames = listOf("absent"))))
        assertEquals("NONE", empty["toolConfig"]!!.jsonObject["functionCallingConfig"]!!.jsonObject["mode"]!!.jsonPrimitive.content)
    }

    @Test fun `Nano Banana21 has its own resolutions thinking controls and search capabilities`() {
        val selected = model("Gemini Nano Banana 2.1")
        assertEquals(ModelType.IMAGE, selected.type)
        assertEquals(131_072, selected.contextWindowTokens)
        val constraints = GoogleProvider(client).imageGenerationConstraints(ProviderSetting.Google(), selected)
        assertTrue(constraints.supportsGeneration); assertTrue(constraints.supportsEdit)
        assertEquals(setOf("1K", "2K", "4K"), constraints.supportedResolutionValues)
        assertEquals(setOf("minimal", "medium", "high"), constraints.supportedThinkingValues)
        assertEquals(14, constraints.maxReferenceImages)
        assertTrue(constraints.supportsWebSearchGrounding); assertTrue(constraints.supportsImageSearchGrounding)
    }
}
