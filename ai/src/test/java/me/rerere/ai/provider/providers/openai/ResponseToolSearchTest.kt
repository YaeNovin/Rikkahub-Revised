package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseToolSearchTest {
    private val api = ResponseAPI(OkHttpClient())

    @Test
    fun `Responses tool search is emitted only for supported official Responses models`() {
        val model = Model(modelId = "gpt-5.4", abilities = listOf(ModelAbility.TOOL))
        val tools = listOf(tool("get_text_capabilities"), tool("workspace_execute", deferred = true))
        val request = api.buildRequestBody(
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = true),
            listOf(UIMessage.user("open a workspace file")),
            TextGenerationParams(model = model, tools = tools),
            stream = false,
        )
        val definitions = request["tools"]!!.jsonArray
        assertTrue(definitions.any { it.jsonObject["type"]?.jsonPrimitive?.content == "tool_search" })
        val namespace = definitions.single { it.jsonObject["type"]?.jsonPrimitive?.content == "namespace" }.jsonObject
        assertEquals("rikkahub", namespace["name"]!!.jsonPrimitive.content)
        val deferred = namespace["tools"]!!.jsonArray.single().jsonObject
        assertEquals("workspace_execute", deferred["name"]!!.jsonPrimitive.content)
        assertTrue(deferred["defer_loading"]!!.jsonPrimitive.content.toBoolean())
        assertFalse(definitions.filter { it.jsonObject["type"]?.jsonPrimitive?.content == "function" }
            .any { it.jsonObject.containsKey("defer_loading") })

        for ((provider, unsupportedModel) in listOf(
            ProviderSetting.OpenAI(baseUrl = "https://relay.example/v1", useResponseApi = true) to model,
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = true) to
                Model(modelId = "gpt-5.3", abilities = listOf(ModelAbility.TOOL)),
        )) {
            val ordinary = api.buildRequestBody(
                provider,
                listOf(UIMessage.user("hello")),
                TextGenerationParams(model = unsupportedModel, tools = tools),
                stream = false,
            )["tools"]!!.jsonArray
            assertFalse(ordinary.any { it.jsonObject["type"]?.jsonPrimitive?.content in setOf("tool_search", "namespace") })
            assertTrue(ordinary.filter { it.jsonObject["type"]?.jsonPrimitive?.content == "function" }
                .all { !it.jsonObject.containsKey("defer_loading") })
        }
    }

    @Test
    fun `Responses search call and output replay in original order`() {
        val rawCall = buildJsonObject {
            put("type", "tool_search_call")
            put("id", "ts_1")
            put("call_id", "call_search_1")
            put("status", "completed")
            put("execution", "server")
            put("arguments", "{\"query\":\"workspace file\"}")
        }
        val rawOutput = buildJsonObject {
            put("type", "tool_search_output")
            put("call_id", "call_search_1")
            put("tools", "loaded")
        }
        val result = api.parseResponseOutput(json.parseToJsonElement(buildJsonObject {
            put("id", "resp_1")
            put("model", "gpt-5.4")
            put("status", "completed")
            put("output", kotlinx.serialization.json.buildJsonArray { add(rawCall); add(rawOutput) })
        }.toString()).jsonObject)
        val serverTool = result.message.parts.single() as UIMessagePart.ServerTool
        assertEquals("call_search_1", serverTool.toolCallId)

        val replay = api.buildMessages(listOf(UIMessage.user("open a workspace file"), result.message))
        val replayedSearchItems = replay.map { it.jsonObject }.filter { item ->
            item["type"]?.jsonPrimitive?.content in setOf("tool_search_call", "tool_search_output")
        }
        assertEquals(listOf(rawCall, rawOutput), replayedSearchItems)
    }

    @Test
    fun `Responses namespace on a function call survives parsing and history replay`() {
        val rawFunctionCall = buildJsonObject {
            put("type", "function_call")
            put("call_id", "call_workspace_1")
            put("name", "workspace_execute")
            put("namespace", "rikkahub")
            put("arguments", "{\"command\":\"pwd\"}")
        }
        val result = api.parseResponseOutput(buildJsonObject {
            put("id", "resp_namespace_1")
            put("model", "gpt-5.4")
            put("status", "completed")
            put("output", kotlinx.serialization.json.buildJsonArray { add(rawFunctionCall) })
        })
        val call = result.message.parts.single() as UIMessagePart.Tool
        assertEquals(
            "rikkahub",
            call.metadata?.get(RESPONSE_TOOL_NAMESPACE_METADATA_KEY)?.jsonPrimitive?.content,
        )

        val executedCall = call.copy(output = listOf(UIMessagePart.Text("/workspace")))
        val replayedCall = api.buildMessages(listOf(
            UIMessage.user("run pwd"),
            result.message.copy(parts = listOf(executedCall)),
        ))
            .map { it.jsonObject }
            .single { it["type"]?.jsonPrimitive?.content == "function_call" }
        assertEquals("rikkahub", replayedCall["namespace"]?.jsonPrimitive?.content)
        assertEquals("workspace_execute", replayedCall["name"]?.jsonPrimitive?.content)
    }

    private fun tool(name: String, deferred: Boolean = false) = Tool(
        name = name,
        description = "Tool $name",
        parameters = { InputSchema.Obj(properties = buildJsonObject {}) },
        execute = { emptyList<UIMessagePart>() },
        deferLoading = deferred,
    )
}
