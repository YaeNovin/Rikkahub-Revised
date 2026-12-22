package me.rerere.ai.provider.providers.claude

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ClaudeGenerationOptions
import me.rerere.ai.provider.ClaudeInferenceGeo
import me.rerere.ai.provider.ClaudeParallelToolCalls
import me.rerere.ai.provider.ClaudeResponseFormat
import me.rerere.ai.provider.ClaudeServiceTier
import me.rerere.ai.provider.ClaudeThinkingDisplay
import me.rerere.ai.provider.ClaudeToolChoice
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderRequestChannel
import me.rerere.ai.provider.ProviderRequestOperation
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ClaudeOptionsRequestTest {
    private lateinit var provider: ClaudeProvider

    @Before
    fun setUp() {
        provider = ClaudeProvider(OkHttpClient())
    }

    @Test
    fun `recognizes only supported Claude model generations and official request channel`() {
        listOf(
            "claude-sonnet-4-6",
            "claude-sonnet-5",
            "claude-opus-4-6",
            "claude-opus-4-7",
            "claude-opus-4-8",
            "claude-opus-5",
            "claude-fable-5",
            "claude-fable-5-1",
            "anthropic/claude-sonnet-4-6",
            "anthropic.claude-opus-4-6-v1:0",
            "claude-3-7-sonnet-20250219",
            "claude-sonnet-4-20250514",
            "claude-opus-4-20250514",
            "claude-sonnet-4-5-20250929",
            "claude-opus-4-5-20251101",
            "claude-haiku-4-5-20251001",
            "claude-mythos-5",
            "claude-mythos-preview",
        ).forEach { assertTrue("model=$it", resolveClaudeModelParameterSupport(it).available) }
        listOf(
            "gpt-5.6",
            "grok-4.6",
            "claudeish-model",
            "claude-3-5-sonnet-20241022",
            "claude-sonnet-4-4",
        ).forEach {
            assertFalse("model=$it", resolveClaudeModelParameterSupport(it).available)
        }
        assertEquals(
            ProviderRequestChannel.ANTHROPIC_API,
            ProviderSetting.Claude(baseUrl = "https://api.anthropic.com/v1").requestChannel(),
        )
        val opus46 = resolveClaudeModelParameterSupport("claude-opus-4-6")
        assertFalse(opus46.supportsManualThinking)
        assertTrue(opus46.supportsAdaptiveThinking)
        assertTrue(opus46.supportsSamplingParameters)
        assertTrue(resolveClaudeModelParameterSupport("claude-sonnet-4-5-20250929").supportsToolSearch)
        assertTrue(resolveClaudeModelParameterSupport("claude-haiku-5-5").supportsToolSearch)
        assertFalse(resolveClaudeModelParameterSupport("claude-sonnet-4-4").supportsToolSearch)
    }

    @Test
    fun `Claude Messages adds native search only for supported official models`() {
        val model = Model(modelId = "claude-sonnet-4-5-20250929", abilities = listOf(ModelAbility.TOOL))
        val eager = testTool().copy(name = "get_text_capabilities")
        val deferred = testTool().copy(name = "workspace_execute", deferLoading = true)
        val body = buildRequest(
            model = model,
            tools = listOf(eager, deferred),
            options = ClaudeGenerationOptions(),
        )
        val definitions = body["tools"]!!.jsonArray
        assertEquals("tool_search_tool_bm25_20251119", definitions.first().jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse(definitions.first().jsonObject.containsKey("defer_loading"))
        assertFalse(definitions[1].jsonObject.containsKey("defer_loading"))
        assertTrue(definitions[2].jsonObject["defer_loading"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `current Claude sends supported service tool thinking and schema options`() {
        val body = buildRequest(
            model = Model(
                modelId = "claude-opus-4-8",
                abilities = listOf(ModelAbility.REASONING, ModelAbility.TOOL),
            ),
            reasoningLevel = ReasoningLevel.XHIGH,
            tools = listOf(testTool()),
            options = fullOptions(),
        )

        assertEquals("auto", body["service_tier"]?.jsonPrimitive?.content)
        assertEquals("us", body["inference_geo"]?.jsonPrimitive?.content)
        assertEquals(2, body["stop_sequences"]?.jsonArray?.size)
        assertEquals("auto", body["tool_choice"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals(
            true,
            body["tool_choice"]?.jsonObject?.get("disable_parallel_tool_use")?.jsonPrimitive?.boolean,
        )
        assertEquals("adaptive", body["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals("omitted", body["thinking"]?.jsonObject?.get("display")?.jsonPrimitive?.content)
        assertEquals("xhigh", body["output_config"]?.jsonObject?.get("effort")?.jsonPrimitive?.content)
        assertEquals(
            "json_schema",
            body["output_config"]?.jsonObject?.get("format")?.jsonObject
                ?.get("type")?.jsonPrimitive?.content,
        )
        assertFalse(body.containsKey("top_k"))
    }

    @Test
    fun `Fable 5 keeps adaptive thinking enabled when reasoning is off`() {
        val body = buildRequest(
            model = Model(modelId = "claude-fable-5"),
            reasoningLevel = ReasoningLevel.OFF,
            options = fullOptions(),
        )

        assertEquals("adaptive", body["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals("omitted", body["thinking"]?.jsonObject?.get("display")?.jsonPrimitive?.content)
    }

    @Test
    fun `Fable 5 1 keeps required adaptive thinking enabled`() {
        val body = buildRequest(
            model = Model(modelId = "claude-fable-5-1"),
            reasoningLevel = ReasoningLevel.OFF,
            options = fullOptions(),
        )

        assertEquals("adaptive", body["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
    }

    @Test
    fun `Fable 5 1 maps unsupported forced tool use to auto`() {
        val support = resolveClaudeModelParameterSupport("claude-fable-5-1")
        val body = buildRequest(
            model = Model(
                modelId = "claude-fable-5-1",
                abilities = listOf(ModelAbility.REASONING, ModelAbility.TOOL),
            ),
            tools = listOf(testTool()),
            options = fullOptions(),
        )

        assertFalse(support.supportsForcedToolChoice)
        assertEquals("auto", body["tool_choice"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals(
            true,
            body["tool_choice"]?.jsonObject?.get("disable_parallel_tool_use")?.jsonPrimitive?.boolean,
        )
    }

    @Test
    fun `Fable 5 required adaptive thinking takes precedence over forced tool use`() {
        val support = resolveClaudeModelParameterSupport("claude-fable-5")
        val body = buildRequest(
            model = Model(
                modelId = "claude-fable-5",
                abilities = listOf(ModelAbility.REASONING, ModelAbility.TOOL),
            ),
            tools = listOf(testTool()),
            options = fullOptions(),
        )

        assertTrue(support.supportsForcedToolChoice)
        assertEquals("adaptive", body["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals("auto", body["tool_choice"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
    }

    @Test
    fun `Claude 46 sampling is sent only with thinking off`() {
        val body = buildRequest(
            model = Model(
                modelId = "claude-sonnet-4-6",
                abilities = listOf(ModelAbility.REASONING),
            ),
            reasoningLevel = ReasoningLevel.OFF,
            temperature = 0.4f,
            topP = 0.9f,
            options = fullOptions().copy(responseFormat = ClaudeResponseFormat.AUTO),
        )

        assertEquals("disabled", body["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals(0.4f, body["temperature"]?.jsonPrimitive?.float)
        assertEquals(0.9f, body["top_p"]?.jsonPrimitive?.float)
        assertEquals(40, body["top_k"]?.jsonPrimitive?.int)
    }

    @Test
    fun `Claude 47 and later omit rejected sampling controls`() {
        val body = buildRequest(
            model = Model(modelId = "claude-opus-4-7"),
            reasoningLevel = ReasoningLevel.OFF,
            temperature = 0.4f,
            topP = 0.9f,
            options = fullOptions(),
        )

        assertFalse(body.containsKey("temperature"))
        assertFalse(body.containsKey("top_p"))
        assertFalse(body.containsKey("top_k"))
    }

    @Test
    fun `unsupported service tier and format are not sent`() {
        val opus5 = buildRequest(
            model = Model(modelId = "claude-opus-5"),
            options = fullOptions(),
        )
        val sonnet44 = buildRequest(
            model = Model(modelId = "claude-sonnet-4-4"),
            options = fullOptions(),
        )

        assertFalse(opus5.containsKey("service_tier"))
        assertFalse(
            sonnet44["output_config"]?.jsonObject?.containsKey("format") == true,
        )
    }

    @Test
    fun `non Claude model never receives stored Claude options`() {
        val body = buildRequest(
            model = Model(modelId = "custom-anthropic-model"),
            temperature = 0.4f,
            topP = 0.9f,
            options = fullOptions(),
        )

        listOf(
            "service_tier",
            "inference_geo",
            "stop_sequences",
            "top_k",
            "tool_choice",
            "output_config",
        )
            .forEach { assertFalse("field=$it", body.containsKey(it)) }
    }

    @Test
    fun `diagnostics summarize Anthropic messages media tools cache and custom body`() {
        val requestBody = Json.parseToJsonElement(
            """
            {
              "model":"claude-opus-4-8",
              "messages":[
                {"role":"user","content":[
                  {"type":"text","text":"private prompt"},
                  {"type":"image","source":{"type":"base64","media_type":"image/png","data":"private image"}}
                ]}
              ],
              "system":[{"type":"text","text":"private system"}],
              "max_tokens":4096,
              "tools":[
                {"name":"lookup","input_schema":{"type":"object"}},
                {"type":"web_search_20250305","name":"web_search"}
              ],
              "cache_control":{"type":"ephemeral","ttl":"1h"}
            }
            """.trimIndent()
        ).jsonObject

        val diagnostics = requestBody.claudeRequestDiagnostics(
            providerSetting = ProviderSetting.Claude(
                baseUrl = "https://api.anthropic.com/v1",
            ),
            operation = ProviderRequestOperation.TEXT_GENERATION,
            hasCustomBody = true,
        )

        assertEquals("1", diagnostics.parameters["messages.count"])
        assertEquals("1", diagnostics.parameters["system.blocks"])
        assertEquals("1", diagnostics.parameters["content.textBlocks"])
        assertEquals("1", diagnostics.parameters["content.imageBlocks"])
        assertEquals("2", diagnostics.parameters["tools.count"])
        assertEquals("1", diagnostics.parameters["tools.function.count"])
        assertEquals("1", diagnostics.parameters["tools.server.count"])
        assertEquals("ephemeral", diagnostics.parameters["cache_control.type"])
        assertEquals("1h", diagnostics.parameters["cache_control.ttl"])
        assertEquals("configured", diagnostics.parameters["customBody"])
        assertFalse(diagnostics.parameters.values.any { "private" in it })
    }

    private fun fullOptions() = ClaudeGenerationOptions(
        serviceTier = ClaudeServiceTier.AUTO,
        inferenceGeo = ClaudeInferenceGeo.US,
        parallelToolCalls = ClaudeParallelToolCalls.DISABLED,
        toolChoice = ClaudeToolChoice.ANY,
        stopSequences = listOf("END", "STOP"),
        topK = 40,
        thinkingDisplay = ClaudeThinkingDisplay.OMITTED,
        responseFormat = ClaudeResponseFormat.JSON_SCHEMA,
        responseJsonSchema = """{"type":"object","properties":{"answer":{"type":"string"}},"required":["answer"],"additionalProperties":false}""",
    )

    private fun testTool(): Tool = Tool(
        name = "lookup",
        description = "test",
        parameters = { InputSchema.Obj(properties = JsonObject(emptyMap())) },
        execute = { emptyList() },
    )

    private fun buildRequest(
        model: Model,
        reasoningLevel: ReasoningLevel = ReasoningLevel.OFF,
        temperature: Float? = null,
        topP: Float? = null,
        tools: List<Tool> = emptyList(),
        options: ClaudeGenerationOptions,
        providerSetting: ProviderSetting.Claude = ProviderSetting.Claude(baseUrl = "https://api.anthropic.com/v1"),
    ): JsonObject {
        val method = ClaudeProvider::class.java.getDeclaredMethod(
            "buildMessageRequest",
            ProviderSetting.Claude::class.java,
            List::class.java,
            TextGenerationParams::class.java,
            Boolean::class.javaPrimitiveType,
        )
        method.isAccessible = true
        return method.invoke(
            provider,
            providerSetting,
            listOf(UIMessage.user("hello")),
            TextGenerationParams(
                model = model,
                reasoningLevel = reasoningLevel,
                temperature = temperature,
                topP = topP,
                tools = tools,
                claudeOptions = options,
            ),
            false,
        ) as JsonObject
    }
}
