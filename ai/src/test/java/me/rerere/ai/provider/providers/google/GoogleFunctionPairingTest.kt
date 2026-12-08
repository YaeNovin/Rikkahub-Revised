package me.rerere.ai.provider.providers.google

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.*
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.ui.*
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.InvocationTargetException

class GoogleFunctionPairingTest {
    private val model = Model(modelId = "gemini-3.5-flash", abilities = listOf(ModelAbility.TOOL))
    private fun obj(value: String) = Json.parseToJsonElement(value).jsonObject
    private fun native(calls: String, results: String) = obj("""{"contents":[
        {"role":"model","parts":[$calls]}, {"role":"user","parts":[$results]}]}""")
    private fun call(id: String, name: String = "lookup") = """{"functionCall":{"id":"$id","name":"$name","args":{}},"thoughtSignature":"opaque+/="}"""
    private fun result(id: String, name: String = "lookup") = """{"functionResponse":{"id":"$id","name":"$name","response":{"result":"ok"}}}"""
    private fun tool(id: String, output: Boolean = true) = UIMessagePart.Tool("local-$id", "lookup", "{}",
        output = if (output) listOf(UIMessagePart.Text("ok")) else emptyList(),
        metadata = GoogleThoughtMetadata("signed-$id", id).toMetadata())
    private fun nativeBody(messages: List<UIMessage>): JsonObject {
        val method = GoogleProvider::class.java.getDeclaredMethod("buildCompletionRequestBody", List::class.java, TextGenerationParams::class.java)
            .apply { isAccessible = true }
        return method.invoke(GoogleProvider(OkHttpClient()), messages, TextGenerationParams(model)) as JsonObject
    }
    private fun functions(body: JsonObject, field: String) = body.getValue("contents").jsonArray
        .flatMap { it.jsonObject.getValue("parts").jsonArray }.mapNotNull { it.jsonObject[field] as? JsonObject }

    @Test fun `native parallel results match unique IDs and names without changing signed calls`() {
        val body = native(call("a") + "," + call("b"), result("b") + "," + result("a"))
        assertEquals(body, body.withValidatedGoogleFunctionPairs())
        assertTrue(body.toString().contains("opaque+/="))
        // A consumed ID may appear in a later independent batch; only pending calls are matched.
        val next = JsonObject(body + ("contents" to JsonArray(body.getValue("contents").jsonArray + body.getValue("contents").jsonArray)))
        assertEquals(next, next.withValidatedGoogleFunctionPairs())
    }

    @Test fun `native malformed response IDs names counts and ambiguous calls are blocked`() {
        val invalid = listOf(
            native(call("a"), result("b")), native(call("a"), result("a", "other")),
            native(call("a"), """{"functionResponse":{"name":"lookup","response":{}}}"""),
            native(call("a") + "," + call("b"), result("a") + "," + result("a")),
            native(call("a") + "," + call("a"), result("a") + "," + result("a")),
            native(call("a"), """{"text":"not a tool result"}"""),
            native("""{"text":"not a call"}""", result("a")),
            obj("""{"contents":[{"role":"model","parts":[${call("a")}]}]}"""),
            native(call("a"), """{"functionResponse":{"id":2,"name":"lookup","response":{}}}"""),
        )
        invalid.forEach { body ->
            val failure = assertThrows(IllegalArgumentException::class.java) { body.withValidatedGoogleFunctionPairs() }
            assertTrue(failure.message!!.contains("工具上下文不完整"))
        }
    }

    @Test fun `legacy ID-less parallel calls retain name and positional matching`() {
        val calls = """{"functionCall":{"name":"lookup","args":{}}}"""
        val results = """{"functionResponse":{"name":"lookup","response":{"result":"ok"}}}"""
        val body = native("$calls,$calls", "$results,$results")
        assertEquals(body, body.withValidatedGoogleFunctionPairs())
        assertThrows(IllegalArgumentException::class.java) { native(calls, result("invented-local-id")).withValidatedGoogleFunctionPairs() }
    }

    @Test fun `stream fragments retain provider ID signature and local metadata into the next native request`() {
        val decoder = GoogleStreamDecoder("response", model.modelId)
        val handler = StreamChunkHandler(model)
        var messages = listOf(UIMessage.user("look up"))
        val chunks = decoder.accept(SseEvent(data = """{"candidates":[{"content":{"parts":[
            {"functionCall":{"id":"a","name":"lookup","args":null},"thoughtSignature":"signed-a"}]}}]}""")).chunks +
            decoder.accept(SseEvent(data = """{"candidates":[{"content":{"parts":[
            {"functionCall":{"name":"lookup","args":{"q":"test"}}}]},"finishReason":"STOP"}]}""")).chunks
        chunks.forEach { messages = handler.handle(messages, it) }
        val parsed = messages.last().getTools().single()
        assertEquals("a", parsed.metadataAs<GoogleThoughtMetadata>()?.functionCallId)
        assertEquals("signed-a", parsed.metadataAs<GoogleThoughtMetadata>()?.thoughtSignature)
        assertEquals("test", parsed.inputAsJson().jsonObject["q"]!!.jsonPrimitive.content)
        val executed = messages.dropLast(1) + messages.last().copy(parts = listOf(parsed.copy(output = listOf(UIMessagePart.Text("ok")))))
        val body = nativeBody(executed)
        assertEquals("a", functions(body, "functionCall").single()["id"]!!.jsonPrimitive.content)
        assertEquals("a", functions(body, "functionResponse").single()["id"]!!.jsonPrimitive.content)
        assertTrue(body.toString().contains("signed-a"))
    }

    @Test fun `parallel fragmented calls route by ID or an unambiguous name and reject guesses`() {
        val decoder = GoogleStreamDecoder("response", model.modelId)
        val handler = StreamChunkHandler(model)
        var messages = listOf(UIMessage.user("parallel"))
        fun accept(parts: String) {
            decoder.accept(SseEvent(data = """{"candidates":[{"content":{"parts":[$parts]}}]}""")).chunks
                .forEach { messages = handler.handle(messages, it) }
        }
        accept("""{"functionCall":{"id":"a","name":"lookup","args":{}}}, {"functionCall":{"id":"b","name":"other","args":{}}}""")
        accept("""{"functionCall":{"name":"lookup","args":{"q":"A"}}}""")
        accept("""{"functionCall":{"id":"b","args":{"q":"B"}}}""")
        val tools = messages.last().getTools()
        assertEquals(listOf("lookup", "other"), tools.map { it.toolName })
        assertEquals(listOf("a", "b"), tools.map { it.metadataAs<GoogleThoughtMetadata>()?.functionCallId })
        assertEquals(listOf("A", "B"), tools.map { it.inputAsJson().jsonObject["q"]!!.jsonPrimitive.content })

        val ambiguous = GoogleStreamDecoder("ambiguous", model.modelId)
        ambiguous.accept(SseEvent(data = """{"candidates":[{"content":{"parts":[
            {"functionCall":{"id":"a","name":"lookup","args":{}}}, {"functionCall":{"id":"b","name":"lookup","args":{}}}]}}]}"""))
        assertThrows(IllegalArgumentException::class.java) {
            ambiguous.accept(SseEvent(data = """{"candidates":[{"content":{"parts":[{"functionCall":{"args":{"q":"unknown"}}}]}}]}"""))
        }
        assertThrows(IllegalArgumentException::class.java) { accept("""{"functionCall":{"id":"a","name":"wrong","args":{}}}""") }
    }

    @Test fun `context slicing and pending approvals keep complete native call result pairs`() {
        val assistant = UIMessage.assistant("answer").copy(parts = listOf(tool("a"), tool("pending", output = false),
            UIMessagePart.Text("next round"), tool("b")))
        val source = listOf(UIMessage.user("old"), UIMessage.assistant("old answer"), UIMessage.user("new"), assistant)
        val before = source.toString()
        val body = nativeBody(source.takeLast(2))
        assertEquals(listOf("a", "b"), functions(body, "functionCall").map { it["id"]!!.jsonPrimitive.content })
        assertEquals(listOf("a", "b"), functions(body, "functionResponse").map { it["id"]!!.jsonPrimitive.content })
        assertEquals(before, source.toString())
    }

    @Test fun `Interactions skips unexecuted history and pairs raw call IDs with their results`() {
        val raw = obj("""{"type":"function_call","id":"remote","name":"lookup","arguments":{}}""")
        val executed = tool("a").copy(metadata = GoogleInteractionMetadata(raw, "remote").toMetadata())
        val history = listOf(UIMessage.user("lookup"), UIMessage.assistant("").copy(parts = listOf(tool("pending", false), executed)))
        val body = buildGoogleInteractionsRequest(history, TextGenerationParams(model), false) { null }
        val input = body.getValue("input").jsonArray
        assertEquals(raw, input[1])
        assertEquals("remote", input[2].jsonObject["call_id"]!!.jsonPrimitive.content)
        assertEquals(3, input.size)
        assertTrue(history.last().getTools().first().output.isEmpty())
        val duplicated = history.dropLast(1) + history.last().copy(parts = listOf(executed, executed))
        assertThrows(IllegalArgumentException::class.java) { buildGoogleInteractionsRequest(duplicated, TextGenerationParams(model), false) { null } }
    }

    @Test fun `Interactions rejects unmatched duplicate missing and misnamed function results`() {
        val call = """{"type":"function_call","id":"a","name":"lookup","arguments":{}}"""
        val result = """{"type":"function_result","call_id":"a","name":"lookup","result":[]}"""
        val valid = obj("""{"input":[$call,$result]}""")
        assertEquals(valid, valid.withValidatedInteractionFunctionPairs())
        listOf("$call", result, "$call,$result,$result", "$call,${result.replace("lookup", "other")}",
            "$call,${result.replace("\"a\"", "\"b\"")}").forEach { steps ->
            assertThrows(IllegalArgumentException::class.java) { obj("""{"input":[$steps]}""").withValidatedInteractionFunctionPairs() }
        }
    }

    @Test fun `malformed custom history is repaired before streaming or generation HTTP request`() = runBlocking {
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            val buffer = okio.Buffer(); chain.request().body!!.writeTo(buffer)
            assertFalse(buffer.readUtf8().contains("orphan"))
            assertEquals("historical_text", chain.request().tag(ProviderRequestDiagnostics::class.java)?.parameters?.get("tool_context.recovery"))
            throw java.io.IOException("fixture reached repaired request")
        }.build()
        try {
            val api = GoogleProvider(client)
            for (interactions in listOf(false, true)) {
                val settings = ProviderSetting.Google(baseUrl = "https://fixture.test/v1beta", apiKey = "fixture",
                    gatewayType = GatewayType.GENERIC, useInteractionsApi = interactions)
                val custom = if (interactions) obj("""{"input":[{"type":"function_result","call_id":"orphan","name":"lookup","result":[]}]}""")
                    else obj("""{"contents":[{"role":"user","parts":[${result("orphan")}]}]}""")
                val params = TextGenerationParams(model, customBody = custom.map { CustomBody(it.key, it.value) })
                for (stream in listOf(false, true)) {
                    try {
                        if (stream) api.streamText(settings, listOf(UIMessage.user("test")), params).toList()
                        else api.generateText(settings, listOf(UIMessage.user("test")), params)
                        fail("Fixture must stop the request")
                    } catch (expected: java.io.IOException) { assertTrue(expected.toString().contains("fixture reached repaired request")) }
                }
            }
            assertEquals(4, requests)
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `non streaming response rejects duplicate provider IDs before local tool dispatch`() {
        val method = GoogleProvider::class.java.getDeclaredMethod("parseMessage", JsonObject::class.java).apply { isAccessible = true }
        val error = assertThrows(InvocationTargetException::class.java) {
            method.invoke(GoogleProvider(OkHttpClient()), obj("""{"role":"model","content":{"parts":[${call("a")},${call("a")}]}}"""))
        }
        assertTrue(error.cause is IllegalArgumentException)
    }
}
