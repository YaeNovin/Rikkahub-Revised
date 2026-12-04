package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.CreativeTextToolSettings
import org.junit.Assert.*
import org.junit.Test

class CategorizedCapabilitiesContextTest {
    private fun tools(config: CreativeTextToolSettings): List<Tool> = emptyList<Tool>()
        .withRenderingTools(true, traceryEnabled = config.tracery)
        .withTextGenerationTool(true, config.enabledLibraries()) { error("Refresh must not generate") }
        .withSessionCapabilitiesTool(Assistant(creativeTextTools = config))
    private fun List<Tool>.queries() = filter { it.name in CAPABILITY_QUERY_TOOL_NAMES }
    private fun UIMessagePart.Tool.payload() = Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject
    private suspend fun history(tools: List<Tool>): List<UIMessage> = listOf(UIMessage.assistant("").copy(parts = tools.queries().map {
        UIMessagePart.Tool(it.name, it.name, "{}", it.execute(buildJsonObject {}), metadata = buildJsonObject { put("signature", "unchanged") })
    }))

    @Test fun `old entertainment snapshots update after switches change without touching stored history`() = runBlocking {
        val enabled = tools(CreativeTextToolSettings())
        val original = history(enabled)
        val disabled = tools(CreativeTextToolSettings(false, false, false)).queries()
        val refreshed = original.withCurrentCapabilityTools(disabled)
        val oldPart = original.single().getTools().single { it.toolName == ENTERTAINMENT_CAPABILITIES_TOOL_NAME }
        val newPart = refreshed.single().getTools().single { it.toolName == ENTERTAINMENT_CAPABILITIES_TOOL_NAME }
        assertTrue(oldPart.payload()["creative_text"]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)
        assertFalse(newPart.payload()["creative_text"]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)
        assertFalse(newPart.payload().toString().contains(GENERATE_TEXT_TOOL_NAME))
        assertEquals(oldPart.toolCallId, newPart.toolCallId)
        assertEquals(oldPart.input, newPart.input)
        assertSame(oldPart.metadata, newPart.metadata)
        assertEquals(original.map { it.id }, refreshed.map { it.id })
        assertEquals(refreshed, refreshed.withCurrentCapabilityTools(disabled))
        assertEquals(refreshed, original.withCurrentCapabilityTools(disabled))
    }

    @Test fun `cache distinguishes categories with identical inputs and memoizes duplicate queries`() = runBlocking {
        val current = tools(CreativeTextToolSettings()).queries()
        val original = history(current)
        val duplicate = original.single().getTools().first().copy(toolCallId = "duplicate")
        val calls = mutableMapOf<String, Int>()
        val counted = current.map { tool -> tool.copy(execute = { input ->
            calls[tool.name] = (calls[tool.name] ?: 0) + 1
            tool.execute(input)
        }) }
        val refreshed = (original + UIMessage.assistant("").copy(parts = listOf(duplicate))).withCurrentCapabilityTools(counted)
        assertEquals(CAPABILITY_QUERY_TOOL_NAMES.associateWith { 1 }, calls)
        CapabilityCategory.entries.forEach { category ->
            val part = refreshed.first().getTools().single { it.toolName == category.queryTool }
            assertEquals(category.id, part.payload()["category"]!!.jsonPrimitive.content)
        }
    }

    @Test fun `legacy aggregate results become a category directory and never retain old flags`() = runBlocking {
        val legacy = UIMessagePart.Tool("old", SESSION_CAPABILITIES_TOOL_NAME, "{}", listOf(UIMessagePart.Text("""{"creative_text":{"enabled":true}}""")))
        val original = listOf(UIMessage.assistant("").copy(parts = listOf(legacy)))
        val payload = original.withCurrentCapabilityTools(tools(CreativeTextToolSettings()).queries()).single().getTools().single().payload()
        assertEquals("replaced_by_category_queries", payload["status"]!!.jsonPrimitive.content)
        assertEquals(4, payload["query_tools"]!!.jsonObject.size)
        assertFalse("creative_text" in payload)
        assertEquals(legacy.output, original.single().getTools().single().output)
    }

    @Test fun `missing queries invalidate old results and failures never send stale library parameters`() = runBlocking {
        val original = history(tools(CreativeTextToolSettings()))
        val absent = original.withCurrentCapabilityTools(emptyList())
        assertTrue(absent.single().getTools().all { it.payload()["snapshot_scope"]!!.jsonPrimitive.content == "historical_not_current" })
        val broken = tools(CreativeTextToolSettings()).queries().map { it.copy(execute = { error("private diagnostic") }) }
        val failed = original.withCurrentCapabilityTools(broken)
        assertTrue(failed.single().getTools().all { !it.payload().toString().contains("private diagnostic") && "creative_text" !in it.payload() })
        val cancelled = broken.map { it.copy(execute = { throw CancellationException("stop") }) }
        assertTrue(runCatching { original.withCurrentCapabilityTools(cancelled) }.exceptionOrNull() is CancellationException)
    }

    @Test fun `pending queries and paid generation results never execute during refresh`() = runBlocking {
        val pending = UIMessagePart.Tool("pending", ENTERTAINMENT_CAPABILITIES_TOOL_NAME, "{}", approvalState = ToolApprovalState.Pending)
        val generated = UIMessagePart.Tool("generated", GENERATE_TEXT_TOOL_NAME, "{}", listOf(UIMessagePart.Text("saved result")))
        val original = listOf(UIMessage.assistant("").copy(parts = listOf(pending, generated)))
        assertSame(original, original.withCurrentCapabilityTools(tools(CreativeTextToolSettings()).queries()))
        assertTrue(runCatching { original.withCurrentCapabilityTools(listOf(Tool(GENERATE_TEXT_TOOL_NAME, "bad", execute = { error("Must not execute") }))) }.isFailure)
    }

    @Test fun `saved renderer format queries refresh the tracery switch too`() = runBlocking {
        val before = tools(CreativeTextToolSettings()).single { it.name == LIST_RENDERERS_TOOL_NAME }
        val input = buildJsonObject { put("renderer", "tracery") }
        val original = listOf(UIMessage.assistant("").copy(parts = listOf(UIMessagePart.Tool("format", before.name, input.toString(), before.execute(input)))))
        val current = tools(CreativeTextToolSettings(tracery = false)).filter { it.name in CURRENT_CAPABILITY_TOOL_NAMES }
        val payload = original.withCurrentCapabilityTools(current).single().getTools().single().payload()
        val renderer = payload["renderers"]!!.jsonArray.single().jsonObject
        assertFalse(renderer["enabled"]!!.jsonPrimitive.boolean)
        assertFalse("example" in renderer)
        assertTrue(original.single().getTools().single().payload()["renderers"]!!.jsonArray.single().jsonObject["enabled"]!!.jsonPrimitive.boolean)
    }
}
