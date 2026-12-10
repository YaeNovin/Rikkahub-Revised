package me.rerere.rikkahub.data.ai.tools

import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.*
import org.junit.Test

class SearchCacheStabilityTest {
    @Test fun `search declarations have no moving date or random example identifiers`() {
        val one = createSearchTools(Settings()).associate { it.name to it.description }
        val two = createSearchTools(Settings()).associate { it.name to it.description }
        assertEquals(one, two)
        assertFalse(one.getValue(SEARCH_WEB_TOOL_NAME).contains("Today is"))
    }

    @Test fun `search citation ids are stable and distinguish result positions`() {
        assertEquals(searchCitationId("https://example.test/page", 0), searchCitationId("https://example.test/page", 0))
        assertNotEquals(searchCitationId("https://example.test/page", 0), searchCitationId("https://example.test/page", 1))
        assertNotEquals(searchCitationId("https://example.test/page", 0), searchCitationId("https://example.test/other", 0))
    }

    @Test fun `persisted search citations retain their original ids and content`() {
        val output = listOf(UIMessagePart.Text("""{"items":[{"id":"legacy-random-id","url":"https://example.test/page","title":"Saved source"}]}"""))
        val tool = UIMessagePart.Tool(toolCallId = "search-1", toolName = SEARCH_WEB_TOOL_NAME,
            input = "{}", output = output)
        val metadata = tool.withSearchWebCitationMetadata(output)
        assertEquals("legacy-random-id", metadata.searchWebCitations().single().id)
        assertEquals(output, metadata.output)
        assertEquals(metadata.searchWebCitations(), metadata.searchWebCitations())
    }
}
