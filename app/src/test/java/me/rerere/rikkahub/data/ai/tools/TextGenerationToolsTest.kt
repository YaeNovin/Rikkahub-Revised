package me.rerere.rikkahub.data.ai.tools

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.*
import org.junit.Test

class TextGenerationToolsTest {
    private fun input(extra: String = "") = Json.parseToJsonElement("""{"engine":"langgen","seed":"世界.1","purpose":"名字"$extra}""")
    @Test fun `langgen has bounded ordered operation history and explicit defaults`() {
        val request = parseTextGenerationRequest(input())
        assertEquals("word", request.runtime["mode"]!!.jsonPrimitive.content)
        assertEquals(3, request.runtime["keys"]!!.jsonArray.size)
        assertEquals("世界.1", request.seed)
        val restored = parseTextGenerationRequest(input(",\"count\":1,\"history\":[{\"mode\":\"phrase\",\"key\":\"river\"}]"))
        assertEquals("name:1", restored.runtime["keys"]!!.jsonArray.single().jsonPrimitive.content)
        assertEquals("phrase", restored.runtime["history"]!!.jsonArray.single().jsonObject["mode"]!!.jsonPrimitive.content)
    }
    @Test fun `invalid types and unsupported cross engine fields fail before execution`() {
        for (extra in listOf(",\"count\":\"3\"", ",\"count\":9", ",\"mode\":\"script\"", ",\"grammar\":{}",
            ",\"keys\":[\"the\",\"x\",\"y\"]", ",\"keys\":[\"x\"]", ",\"history\":[{\"mode\":\"script\",\"key\":\"x\"}]", ",\"unknown\":true")) {
            assertTrue(extra, runCatching { parseTextGenerationRequest(input(extra)) }.isFailure)
        }
    }
    @Test fun `Tracery literals are escaped separately from rules`() {
        val request = parseTextGenerationRequest(Json.parseToJsonElement("""{"engine":"tracery","seed":"世界.1","purpose":"故事","grammar":{"origin":"#hero#"},"literal_symbols":{"hero":["名#[]\\称"]}}"""))
        assertEquals("名\\#\\[\\]\\\\称", request.runtime["grammar"]!!.jsonObject["hero"]!!.jsonArray.single().jsonPrimitive.content)
        assertTrue(runCatching { parseTextGenerationRequest(Json.parseToJsonElement("""{"engine":"tracery","seed":"s","purpose":"p","grammar":{"origin":"x"},"literal_symbols":{"origin":["override"]}}""")) }.isFailure)
    }
    @Test fun `tools return persisted outputs and native markdown without rerunning at render time`() = runBlocking {
        var calls = 0
        val tool = createTextGenerationTool {
            calls++
            buildJsonObject { put("version", "0.7.1"); put("items", buildJsonArray { add(buildJsonObject { put("text", "青岚") }) }) }
        }
        val output = Json.parseToJsonElement((tool.execute(input()).single() as UIMessagePart.Text).text).jsonObject
        assertEquals(1, calls)
        assertEquals("ok", output["status"]!!.jsonPrimitive.content)
        assertTrue(output["markdown"]!!.jsonPrimitive.content.contains("[青岚](#rk-candidate)"))
        assertTrue(tool.systemPrompt(me.rerere.ai.provider.Model(), emptyList()).contains("immediately sends"))
    }
    @Test fun `tool errors are structured and cancellation is propagated`() = runBlocking {
        val invalid = createTextGenerationTool { error("bad grammar") }
        val result = Json.parseToJsonElement((invalid.execute(input()).single() as UIMessagePart.Text).text).jsonObject
        assertEquals("error", result["status"]!!.jsonPrimitive.content)
        val cancelled = createTextGenerationTool { throw CancellationException("stop") }
        assertTrue(runCatching { cancelled.execute(input()) }.exceptionOrNull() is CancellationException)
    }

    @Test fun `escaped output is bounded before the generic tool pipeline can truncate its JSON`() = runBlocking {
        val tool = createTextGenerationTool {
            buildJsonObject { put("items", buildJsonArray { add(buildJsonObject { put("text", "\\".repeat(8192)) }) }) }
        }
        val result = Json.parseToJsonElement((tool.execute(input()).single() as UIMessagePart.Text).text).jsonObject
        assertEquals("error", result["status"]!!.jsonPrimitive.content)
        assertTrue(result["error"]!!.jsonPrimitive.content.contains("budget"))
    }

    @Test fun `lexicon exposes stable entity and world fields with strict engine boundaries`() {
        fun parse(extra: String) = parseTextGenerationRequest(Json.parseToJsonElement("""{"engine":"lexicon","seed":"world.1","purpose":"人物姓名"$extra}"""))
        val request = parse(",\"kind\":\"full\",\"count\":2,\"entity_ids\":[\"hero:1\",\"hero:2\"]")
        assertEquals("elvish", request.runtime["culture"]!!.jsonPrimitive.content)
        assertEquals("candidates", request.presentation)
        assertEquals("full", request.runtime["kind"]!!.jsonPrimitive.content)
        for (extra in listOf(",\"culture\":\"missing\"", ",\"kind\":\"word\"", ",\"kind\":\"dialect\"", ",\"mode\":\"word\"", ",\"history\":[]", ",\"entity_ids\":[\"same\",\"same\",\"same\"]", ",\"glosses\":{\"river\":true}")) {
            assertTrue(extra, runCatching { parse(extra) }.isFailure)
        }
        val words = parse(",\"count\":1,\"kind\":\"word\",\"meanings\":[\"river\"],\"glosses\":{\"river\":\"河\"}")
        assertEquals("河", words.runtime["glosses"]!!.jsonObject["river"]!!.jsonPrimitive.content)
    }
}
