package me.rerere.rikkahub.data.ai.tools

import me.rerere.search.SearchResult
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchImagePartsTest {
    @Test
    fun `only bounded https image results become model image parts`() {
        val result = SearchResult(
            items = emptyList(),
            images = listOf(
                "http://insecure.example/a.png",
                "https://example.com/a.png",
                "https://127.0.0.1/private.png",
                "https://printer.local/image.png",
                "https://service.internal/image.png",
                "https://test.invalid/image.png",
                "https://user:secret@example.com/credentials.png",
                "https://example.com/a.png",
                "data:image/png;base64,AAAA",
                "https://example.com/b.png",
                "https://example.com/c.png",
                "https://example.com/d.png",
                "https://example.com/e.png",
            ),
        )

        val parts = result.searchImageParts()

        assertEquals(4, parts.size)
        assertEquals(
            listOf(
                "https://example.com/a.png",
                "https://example.com/b.png",
                "https://example.com/c.png",
                "https://example.com/d.png",
            ),
            parts.map { it.url },
        )
        assertTrue(parts.all { it.metadata?.get("source")?.toString() == "\"search_web\"" })
    }

    @Test
    fun `only search tool image urls are exposed to automatic rendering`() {
        val searchTool = UIMessagePart.Tool(
            toolCallId = "search-1",
            toolName = "search_web",
            input = "{}",
            output = listOf(
                UIMessagePart.Text("""{"images":["https://images.example/a.jpg","http://images.example/no.png","https://images.example/a.jpg"]}"""),
                UIMessagePart.Image("https://images.example/b.jpg"),
            ),
        )
        assertEquals(
            setOf("https://images.example/a.jpg", "https://images.example/b.jpg"),
            searchTool.searchWebImageUrls(),
        )
        assertTrue(searchTool.copy(toolName = "fetch_url").searchWebImageUrls().isEmpty())
    }
}
