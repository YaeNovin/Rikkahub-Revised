package me.rerere.rikkahub.data.ai.mcp

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.web.dto.configurationPublic
import org.junit.Assert.*
import org.junit.Test

class AnySearchMcpTest {
    @Test fun `preset uses hosted streamable HTTP without anonymous Authorization`() {
        val config = anySearchMcpServer()
        assertEquals(ANYSEARCH_MCP_URL, config.url)
        assertEquals(listOf("X-Anysearch-Client" to "mcp/1.0.0"), config.connectionKey().headers)
        assertTrue(config.commonOptions.tools.isEmpty()) // discover, never ship stale schemas
        assertTrue(config.hasValidAnySearchApiKey())
    }

    @Test fun `key edits remove duplicate headers and blank restores anonymous access`() {
        val config = anySearchMcpServer().copy(commonOptions = McpCommonOptions(name = "AnySearch", headers = listOf(
            "authorization" to "Bearer old", "AUTHORIZATION" to "Bearer older", "X-Foo" to "kept",
        )))
        val keyed = config.withAnySearchApiKey(" synthetic ")
        assertEquals("synthetic", keyed.anySearchApiKey())
        assertEquals(1, keyed.connectionKey().headers.count { it.first.equals("Authorization", true) })
        assertTrue("X-Foo" to "kept" in keyed.commonOptions.headers)
        assertNotEquals(keyed.connectionKey(), keyed.withAnySearchApiKey("").connectionKey())
        assertFalse(keyed.withAnySearchApiKey("").connectionKey().headers.any { it.first.equals("Authorization", true) })
        assertFalse(keyed.toString().contains("synthetic"))
        assertFalse(configurationPublic(JsonInstant.encodeToJsonElement(McpServerConfig.serializer(), keyed)).toString().contains("synthetic"))
    }

    @Test fun `invalid key pools are rejected without breaking registry connection comparisons`() {
        val config = anySearchMcpServer(apiKey = "one,two")
        assertFalse(config.hasValidAnySearchApiKey())
        assertEquals(config.connectionKey(), config.connectionKey())
    }

    @Test fun `only official canonical endpoints get preset behavior`() {
        assertTrue(anySearchMcpServer().copy(url = "https://API.ANYSEARCH.COM:443/mcp/").isAnySearchMcp())
        for (url in listOf("http://api.anysearch.com/mcp", "https://api.anysearch.com.evil/mcp", "https://api.anysearch.com/mcp?key=x", "https://api.anysearch.com/rest", "not a URI")) {
            assertFalse(url, anySearchMcpServer().copy(url = url).isAnySearchMcp())
        }
    }

    @Test fun `backup retains protocol and secret while public tools are not invented`() {
        val original: McpServerConfig = anySearchMcpServer(apiKey = "synthetic")
        assertEquals(original, JsonInstant.decodeFromString<McpServerConfig>(JsonInstant.encodeToString(original)))
        val discovered = original.clone(commonOptions = original.commonOptions.copy(tools = listOf(McpTool(name = "search"), McpTool(name = "extract"))))
        val search = "mcp__AnySearch__search"
        assertEquals(listOf(search), listOf(discovered).anySearchToolNames(setOf(original.id), setOf(search)))
        assertTrue(listOf(discovered).anySearchToolNames(emptySet(), setOf(search)).isEmpty())
        assertTrue(listOf(discovered).anySearchToolNames(setOf(original.id), emptySet()).isEmpty())
    }
}
