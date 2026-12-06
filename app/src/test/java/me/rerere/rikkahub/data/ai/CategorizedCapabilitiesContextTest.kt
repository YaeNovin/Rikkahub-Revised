package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.ai.tools.*
import org.junit.Assert.*
import org.junit.Test

class CategorizedCapabilitiesContextTest {
    private val queries = CURRENT_CAPABILITY_TOOL_NAMES.map { name -> Tool(name, "query", execute = { error("No implicit query: $name") }) }
    private fun part(name: String) = UIMessagePart.Tool(name, name, "{}", listOf(UIMessagePart.Text("old-schema".repeat(1000))))
    private fun UIMessagePart.Tool.payload() = Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject

    @Test fun `all discovery categories renderers and workspace results expire on a new user turn`() {
        val old = UIMessage.assistant("").copy(parts = (CURRENT_CAPABILITY_TOOL_NAMES + SESSION_CAPABILITIES_TOOL_NAME).map(::part))
        val history = listOf(UIMessage.user("before"), old, UIMessage.user("now"))
        val compact = history.withCurrentCapabilityTools(queries)
        compact[1].getTools().forEach { tool ->
            assertEquals("historical_not_current", tool.payload()["snapshot_scope"]!!.jsonPrimitive.content)
            assertTrue(tool.output.toString().length < 500)
            assertEquals(if (tool.toolName == SESSION_CAPABILITIES_TOOL_NAME) "unavailable" else "query_again", tool.payload()["status"]!!.jsonPrimitive.content)
        }
        assertEquals(old, history[1])
        assertSame(compact, compact.withCurrentCapabilityTools(queries))
    }

    @Test fun `current category results are retained and absent queries are not automatically restored`() {
        val current = listOf(UIMessage.user("now"), UIMessage.assistant("").copy(parts = queries.map { part(it.name) }))
        assertSame(current, current.withCurrentCapabilityTools(queries))
        val absent = current.withCurrentCapabilityTools(emptyList())
        assertTrue(absent.last().getTools().all { it.payload()["status"]!!.jsonPrimitive.content == "unavailable" })
    }

    @Test fun `not inferring a user turn from partial history prevents sending stale catalogs`() {
        val partial = listOf(UIMessage.assistant("").copy(parts = listOf(part(TEXT_CAPABILITIES_TOOL_NAME))))
        assertEquals("query_again", partial.withCurrentCapabilityTools(queries).single().getTools().single().payload()["status"]!!.jsonPrimitive.content)
    }

    @Test fun `skill catalogs expire but loaded skill instructions remain usable`() {
        val directory = part(SKILL_TOOL_NAME)
        val loaded = directory.copy(toolCallId = "loaded", input = """{"name":"fixture"}""")
        val messages = listOf(UIMessage.assistant("").copy(parts = listOf(directory, loaded)), UIMessage.user("next"))
        val request = messages.withCurrentCapabilityTools(queries)
        assertEquals("query_again", request.first().getTools().first().payload()["status"]!!.jsonPrimitive.content)
        assertEquals(loaded, request.first().getTools().last())
    }

    @Test fun `synthetic user lorebook and reconnect messages do not expire current query results`() {
        val user = UIMessage.user("real question")
        val queried = UIMessage.assistant("").copy(parts = listOf(part(TEXT_CAPABILITIES_TOOL_NAME)))
        val transformed = listOf(user, queried, UIMessage.user("injected reminder"), UIMessage.assistant("continue"))
        assertSame(transformed, transformed.withCurrentCapabilityTools(queries, user.id))
        val withoutUser = transformed.drop(1)
        assertEquals("query_again", withoutUser.withCurrentCapabilityTools(queries, user.id).first().getTools().single().payload()["status"]!!.jsonPrimitive.content)
    }

    @Test fun `normal generated content never becomes a capability marker`() {
        val original = listOf(UIMessage.assistant("").copy(parts = listOf(part(GENERATE_TEXT_TOOL_NAME))))
        assertSame(original, original.withCurrentCapabilityTools(queries))
        assertTrue(runCatching { original.withCurrentCapabilityTools(listOf(Tool(GENERATE_TEXT_TOOL_NAME, "bad", execute = { error("Never run") }))) }.isFailure)
    }
}
