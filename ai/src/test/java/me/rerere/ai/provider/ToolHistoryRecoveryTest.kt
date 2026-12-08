package me.rerere.ai.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.ui.*
import org.junit.Assert.*
import org.junit.Test

class ToolHistoryRecoveryTest {
    private val setting = ProviderSetting.Google(apiKey = "fixture", gatewayType = GatewayType.GENERIC)
    private val params = TextGenerationParams(Model(modelId = "gemini-3.5-flash"), conversationKey = "fixture-thread")
    private fun history() = listOf(UIMessage.user("question"), UIMessage.assistant("answer").copy(parts = listOf(
        UIMessagePart.Text("before", metadata = buildJsonObject { put("signature", "opaque") }),
        UIMessagePart.Tool("old", "lookup", "{}", output = listOf(UIMessagePart.Text("result"), UIMessagePart.Image("file:///fixture.png"))),
    )), UIMessage.user("continue"))
    private fun error(status: Int = 400) = ProviderRequestException(status, null, "functionResponse id must refer to one matching functionCall")
    private fun answer() = TextGenerationResult("r", params.model.modelId, UIMessage.assistant("recovered"))

    @Test fun `repair is outgoing only preserves media and remembers the damaged history`() = runBlocking {
        val recovery = ToolHistoryRecovery()
        val source = history()
        val before = source.toString()
        var attempts = 0
        recovery.generate(setting, source, params) { messages, p ->
            attempts++
            if (attempts == 1) throw error()
            assertTrue(p.toolContextRecovery)
            assertTrue(messages.none { it.getTools().isNotEmpty() })
            assertTrue(messages[1].toText().contains("historical_tool_record"))
            assertTrue(messages[1].toText().contains("result"))
            assertEquals("file:///fixture.png", messages[1].parts.filterIsInstance<UIMessagePart.Image>().single().url)
            assertFalse(messages.toString().contains("opaque"))
            answer()
        }
        assertEquals(2, attempts)
        assertEquals(before, source.toString())
        val nextCall = UIMessagePart.Tool("new", "lookup", "{}", output = listOf(UIMessagePart.Text("new-result")),
            metadata = buildJsonObject { put("signature", "new-signature") })
        val continued = source.toMutableList().apply { this[1] = this[1].copy(parts = this[1].parts + nextCall) }
        recovery.generate(setting, continued, params) { messages, p ->
            assertTrue(p.toolContextRecovery)
            assertEquals(nextCall, messages[1].getTools().single())
            answer()
        }
        val reusedId = UIMessage.assistant("").copy(parts = listOf(nextCall.copy(toolCallId = "old")))
        recovery.generate(setting, source + reusedId, params) { messages, _ ->
            assertEquals(reusedId, messages.last())
            answer()
        }
        assertEquals(before, source.toString())
    }

    @Test fun `broken custom history is removed only from repaired request copy`() = runBlocking {
        val p = params.copy(customBody = listOf(CustomBody("contents", JsonArray(emptyList())), CustomBody("temperature", JsonPrimitive(0.5))))
        var count = 0
        ToolHistoryRecovery().generate(setting, listOf(UIMessage.user("hello")), p) { _, actual ->
            if (++count == 1) throw ToolHistoryContextException("bad pair")
            assertEquals(listOf("temperature"), actual.customBody.map { it.key })
            answer()
        }
        assertEquals(2, p.customBody.size)
        assertEquals(2, count)
    }

    @Test fun `does not retry inbound invalid paid responses auth rate limits or cancellation`() = runBlocking {
        for (failure in listOf(error(401), error(429), ToolHistoryContextException("inbound", false), CancellationException("stop"))) {
            var count = 0
            try {
                ToolHistoryRecovery().generate(setting, history(), params) { _, _ -> count++; throw failure }
                fail("failure must propagate")
            } catch (expected: Exception) { assertSame(failure, expected) }
            assertEquals(1, count)
        }
    }

    @Test fun `only one repair attempt and no retry when request would not change`() = runBlocking {
        for (source in listOf(history(), listOf(UIMessage.user("hello")))) {
            var count = 0
            try { ToolHistoryRecovery().generate(setting, source, params) { _, _ -> count++; throw error() }; fail() }
            catch (expected: ProviderRequestException) { assertEquals(400, expected.statusCode) }
            assertEquals(if (source.size == 1) 1 else 2, count)
        }
    }

    @Test fun `recovery scope isolates provider key model protocol and conversation`() = runBlocking {
        val recovery = ToolHistoryRecovery()
        val source = history()
        var count = 0
        recovery.generate(setting, source, params) { _, _ -> if (++count == 1) throw error(); answer() }
        for (changed in listOf(setting.copy(apiKey = "other"), setting.copy(id = kotlin.uuid.Uuid.random()), setting.copy(baseUrl = "https://other.test/v1beta"))) {
            recovery.generate(changed, source, params) { messages, p -> assertFalse(p.toolContextRecovery); assertEquals(source, messages); answer() }
        }
        for (changed in listOf(params.copy(conversationKey = "other"), params.copy(model = Model(modelId = "gemini-2.5-pro")))) {
            recovery.generate(setting, source, changed) { _, p -> assertFalse(p.toolContextRecovery); answer() }
        }
        recovery.generate(ProviderSetting.OpenAI(apiKey = "fixture"), source, params) { _, p -> assertFalse(p.toolContextRecovery); answer() }
        Unit
    }

    @Test fun `stream retries before output but never replays visible output`() = runBlocking {
        var count = 0
        val chunks = ToolHistoryRecovery().stream(setting, history(), params) { _, _ -> flow {
            if (++count == 1) throw error()
            emit(StreamChunk.TextDelta("t", "recovered"))
        } }.toList()
        assertEquals(2, count)
        assertEquals("recovered", (chunks.single() as StreamChunk.TextDelta).text)
        count = 0
        try {
            ToolHistoryRecovery().stream(setting, history(), params) { _, _ -> flow {
                count++; emit(StreamChunk.TextDelta("t", "partial")); throw error()
            } }.toList()
            fail()
        } catch (expected: ProviderRequestException) { assertEquals(400, expected.statusCode) }
        assertEquals(1, count)
    }

    @Test fun `unrelated models and malformed JSON are never repaired`() = runBlocking {
        var count = 0
        try {
            ToolHistoryRecovery().generate(setting, history(), params.copy(model = Model(modelId = "gpt-6.2"))) { _, _ -> count++; throw error() }
            fail()
        } catch (_: ProviderRequestException) { }
        assertEquals(1, count)
        count = 0
        try {
            ToolHistoryRecovery().generate(setting, history(), params) { _, _ -> count++; throw ProviderRequestException(400, null, "invalid temperature") }
            fail()
        } catch (_: ProviderRequestException) { }
        assertEquals(1, count)
    }
}
