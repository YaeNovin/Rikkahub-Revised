package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.ai.tools.*
import org.junit.Assert.*
import org.junit.Test

class SessionCapabilitiesContextTest {
    private val query = Tool(SESSION_CAPABILITIES_TOOL_NAME, "query", execute = { error("Never auto-query") })
    private val old = UIMessagePart.Tool("old-call", query.name, "{}", listOf(UIMessagePart.Text("x".repeat(20000))),
        metadata = buildJsonObject { put("opaque_provider_metadata", "signature") })
    private fun UIMessagePart.Tool.payload() = Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject

    @Test fun `historical manifests are compacted without executing or changing stored history`() = runBlocking {
        val original = listOf(UIMessage.user("before"), UIMessage.assistant("").copy(parts = listOf(old, UIMessagePart.Text("prose"))), UIMessage.user("now"))
        val request = original.withCurrentSessionCapabilities(query)
        val compact = request[1].getTools().single()
        assertEquals("query_again", compact.payload()["status"]!!.jsonPrimitive.content)
        assertTrue(compact.output.toString().length < 500)
        assertEquals(old, compact.copy(output = old.output))
        assertEquals(20000, (original[1].getTools().single().output.single() as UIMessagePart.Text).text.length)
        assertSame(old.metadata, compact.metadata)
        assertEquals(original.map { it.id }, request.map { it.id })
        assertEquals(original[1].parts.last(), request[1].parts.last())
        assertSame(request, request.withCurrentSessionCapabilities(query))
        assertEquals(request, original.withCurrentSessionCapabilities(query))
    }

    @Test fun `explicit current turn results survive retry until the next user turn`() {
        val current = listOf(UIMessage.user("query"), UIMessage.assistant("").copy(parts = listOf(old)))
        assertSame(current, current.withCurrentSessionCapabilities(query))
        val next = (current + UIMessage.user("next")).withCurrentSessionCapabilities(query)
        assertEquals("historical_not_current", next[1].getTools().single().payload()["snapshot_scope"]!!.jsonPrimitive.content)
    }

    @Test fun `missing interface invalidates even a current turn result without leaking old state`() {
        val current = listOf(UIMessage.user("query"), UIMessage.assistant("").copy(parts = listOf(old)))
        val request = current.withCurrentSessionCapabilities(null)
        assertEquals("unavailable", request[1].getTools().single().payload()["status"]!!.jsonPrimitive.content)
        assertFalse(request[1].getTools().single().payload().containsKey("query_tool"))
    }

    @Test fun `pending calls approvals media and paid outputs remain intact`() {
        val pending = old.copy(output = emptyList(), approvalState = ToolApprovalState.Pending)
        val paid = old.copy(toolName = "generate_image", output = listOf(UIMessagePart.Text("real result")))
        val original = listOf(UIMessage.assistant("").copy(parts = listOf(pending, paid)))
        assertSame(original, original.withCurrentSessionCapabilities(query))
    }

    @Test fun `legacy image dimension schemas are compacted even within the current user turn`() {
        val imageQuery = Tool(IMAGE_PARAMETERS_TOOL_NAME, "query", execute = { error("Never auto-query") })
        val legacy = old.copy(toolName = IMAGE_PARAMETERS_TOOL_NAME, output = listOf(UIMessagePart.Text("""{
            "configuration_id":"old","parameters":{"size":{"type":"string","description":"Custom size: multiple=16"}}
        }""")))
        val original = listOf(UIMessage.user("Generate"), UIMessage.assistant("").copy(parts = listOf(legacy)))
        val outgoing = original.withCurrentCapabilityTools(listOf(imageQuery))
        val replaced = outgoing.last().getTools().single()
        assertEquals("query_again", replaced.payload()["status"]!!.jsonPrimitive.content)
        assertFalse(replaced.output.toString().contains("Custom size"))
        assertSame(legacy.metadata, replaced.metadata)
        assertEquals(legacy.input, replaced.input)
        assertTrue(original.last().getTools().single().output.toString().contains("Custom size"))
        val current = legacy.copy(output = listOf(UIMessagePart.Text(buildJsonObject {
            put("contract_version", IMAGE_PARAMETER_CONTRACT_VERSION)
            put("configuration_id", "current"); put("parameters", buildJsonObject {})
        }.toString())))
        val fresh = listOf(original.first(), original.last().copy(parts = listOf(current)))
        assertSame(fresh, fresh.withCurrentCapabilityTools(listOf(imageQuery)))
        val error = fresh.map { message -> message.copy(parts = message.parts.map { part ->
            if (part is UIMessagePart.Tool) part.copy(output = listOf(UIMessagePart.Text("""{"error":"query a supported parameter"}"""))) else part
        }) }
        assertSame(error, error.withCurrentCapabilityTools(listOf(imageQuery)))
    }
}
