package me.rerere.ai.provider

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import me.rerere.ai.ui.*
import me.rerere.ai.util.json
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProviderMessageScopeTest {
    @Test fun `account switch removes opaque state from request copies and preserves visible history`() {
        val tool = UIMessagePart.Tool("local-call", "search", "{\"q\":\"test\"}",
            output = listOf(UIMessagePart.Text("result"), UIMessagePart.Image("file:///result.png")),
            metadata = GoogleThoughtMetadata("call-signature", "provider-call").toMetadata())
        val answer = UIMessage.assistant("").copy(parts = listOf(
            UIMessagePart.Text("visible answer", GoogleThoughtMetadata("text-signature").toMetadata()),
            UIMessagePart.Reasoning("hidden", metadata = OpenAIReasoningMetadata("old-id", "encrypted").toMetadata()),
            tool,
            UIMessagePart.ServerTool("server-id", "web_search", output = JsonPrimitive("source result"),
                status = ServerToolStatus.COMPLETED, metadata = ServerToolMetadata(
                    protocol = ServerToolProtocol.OPENAI_RESPONSES,
                    call = buildJsonObject { put("id", "server-id") }).toMetadata()),
        )).withProviderScope("provider-a")
        val user = UIMessage.user("follow up").copy(parts = listOf(UIMessagePart.Text("follow up"),
            UIMessagePart.Image("file:///original.png"), UIMessagePart.Document("file:///notes.txt", "notes.txt")))
        val stored = listOf(answer, user)
        val encoded = json.encodeToString(stored)
        assertEquals(stored, stored.forProviderScope("provider-a"))
        val switched = stored.forProviderScope("provider-b")
        assertEquals(user, switched.last())
        assertEquals("visible answer", (switched.first().parts.first() as UIMessagePart.Text).text)
        assertNull(switched.first().parts.first().metadata)
        assertTrue(switched.first().parts.none { it is UIMessagePart.Reasoning || it is UIMessagePart.ServerTool })
        val replayedTool = switched.first().parts.filterIsInstance<UIMessagePart.Tool>().single()
        assertEquals(tool.output, replayedTool.output)
        assertEquals(tool.input, replayedTool.input)
        assertNull(replayedTool.metadata)
        assertTrue(switched.first().parts.filterIsInstance<UIMessagePart.Text>().last().text.contains("source result"))
        assertEquals(encoded, json.encodeToString(stored))
        assertEquals(stored, json.decodeFromString<List<UIMessage>>(encoded).forProviderScope("provider-a"))
    }

    @Test fun `streamed provenance distinguishes providers within a resumed assistant message`() {
        val handler = StreamChunkHandler()
        var history = listOf(UIMessage.user("hello"))
        history = handler.handle(history, StreamChunk.TextDelta("a", "A", GoogleThoughtMetadata("sig-a").toMetadata()).withProviderScope("a"))
        history = handler.handle(history, StreamChunk.TextDelta("b", "B", GoogleThoughtMetadata("sig-b").toMetadata()).withProviderScope("b"))
        val forB = history.forProviderScope("b").last().parts.filterIsInstance<UIMessagePart.Text>()
        assertNull(forB[0].metadataAs<GoogleThoughtMetadata>())
        assertEquals("sig-b", forB[1].metadataAs<GoogleThoughtMetadata>()?.thoughtSignature)
        val forA = history.forProviderScope("a").last().parts.filterIsInstance<UIMessagePart.Text>()
        assertEquals("sig-a", forA[0].metadataAs<GoogleThoughtMetadata>()?.thoughtSignature)
        assertNull(forA[1].metadataAs<GoogleThoughtMetadata>())
        assertEquals("A\nB", history.last().toText())
    }

    @Test fun `legacy untagged state retains compatibility rather than guessing its owner`() {
        val legacy = UIMessage.assistant("old").copy(parts = listOf(
            UIMessagePart.Text("old", GoogleThoughtMetadata("legacy").toMetadata())))
        assertEquals(listOf(legacy), listOf(legacy).forProviderScope("unknown"))
        val imported = legacy.copy(parts = listOf(UIMessagePart.Text("imported", buildJsonObject {
            put("rikkahub_provider_scope", buildJsonObject {})
        })))
        assertEquals(listOf(imported), listOf(imported).forProviderScope("unknown"))
    }

    @Test fun `uploaded media cache is scoped to account endpoint and provider without storing secrets`() {
        val file = File.createTempFile("scoped-media", ".png")
        try {
            file.writeText("synthetic image")
            val setting = ProviderSetting.Google(apiKey = "secret-key-a")
            val original = setting.uploadedMediaCacheKey(file)
            assertNotEquals(original, setting.copy(apiKey = "secret-key-b").uploadedMediaCacheKey(file))
            assertNotEquals(original, setting.copy(id = kotlin.uuid.Uuid.random()).uploadedMediaCacheKey(file))
            assertNotEquals(original, setting.copy(baseUrl = "https://b.test/v1beta").uploadedMediaCacheKey(file))
            assertEquals(original, setting.copy(apiKey = " secret-key-a ", baseUrl = setting.baseUrl + "/").uploadedMediaCacheKey(file))
            file.appendText("edited")
            assertNotEquals(original, setting.uploadedMediaCacheKey(file))
            assertTrue(original.matches(Regex("[0-9a-f]{64}")))
        } finally { file.delete() }
    }
}
