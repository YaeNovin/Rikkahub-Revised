package me.rerere.ai.provider.providers.openai

import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.ui.StreamChunk
import org.junit.Assert.*
import org.junit.Test

class ChatCompletionsNullStreamTest {
    @Test fun `null and malformed optional gateway events do not erase streamed text or usage`() {
        val decoder = ChatCompletionsStreamDecoder()
        val chunks = listOf(
            """{"error":null,"choices":null}""",
            """{"choices":[null]}""",
            """{"choices":[{"delta":null}]}""",
            """{"choices":[{"delta":{"content":"hello","tool_calls":[null],"reasoning_details":[null]}}]}""",
            """{"choices":[{"delta":{"content":" world","tool_calls":null},"finish_reason":"stop"}]}""",
            """{"choices":[],"usage":{"prompt_tokens":4,"completion_tokens":2,"total_tokens":6}}""",
            "[DONE]",
        ).flatMap { decoder.accept(SseEvent(data = it)).chunks }
        assertEquals("hello world", chunks.filterIsInstance<StreamChunk.TextDelta>().joinToString("") { it.text })
        assertEquals(6, chunks.filterIsInstance<StreamChunk.Usage>().single().usage.totalTokens)
        assertEquals(1, chunks.filterIsInstance<StreamChunk.Finish>().size)
        assertTrue(decoder.onClosed().isEmpty())
    }
}
