package me.rerere.rikkahub.data.model

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import org.junit.Assert.*
import org.junit.Test

class CreativeTextToolSettingsTest {
    @Test fun `old assistant backups keep prior availability and disabled choices persist`() {
        val old = Json.decodeFromString<Assistant>("""{"name":"older assistant"}""")
        assertEquals(setOf("langgen", "tracery", "lexicon"), old.creativeTextTools.enabledLibraries())
        val updated = old.copy(creativeTextTools = old.creativeTextTools.copy(tracery = false, lexicon = false))
        val restored = Json.decodeFromString<Assistant>(Json.encodeToString(updated))
        assertEquals(setOf("langgen"), restored.creativeTextTools.enabledLibraries())
        assertEquals(old.localTools, restored.localTools)
        assertTrue(old.creativeTextTools.tracery)
        assertFalse(restored.creativeTextTools.tracery)
        assertTrue(Json.decodeFromString<Assistant>(Json.encodeToString(old.copy(name = "separate"))).creativeTextTools.lexicon)
    }

    @Test fun `disabled library is rejected before parsing or entering a runtime`() = runBlocking {
        var calls = 0
        val tool = createTextGenerationTool(setOf("langgen")) { calls++; error("Must not enter the runtime") }
        val rejected = tool.execute(buildJsonObject { put("engine", "tracery") }).single() as UIMessagePart.Text
        val result = Json.parseToJsonElement(rejected.text).jsonObject
        assertEquals("library_disabled", result["code"]!!.jsonPrimitive.content)
        assertEquals(0, calls)
        val schema = tool.parameters() as InputSchema.Obj
        assertEquals(listOf("langgen"), schema.properties["engine"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertFalse("grammar" in schema.properties)
        assertFalse("culture" in schema.properties)
    }

    @Test fun `request library set is captured and no enabled library means no declaration`() {
        val mutable = mutableSetOf("langgen")
        val tool = createTextGenerationTool(mutable) { error("Not invoked") }
        mutable.add("lexicon")
        val schema = tool.parameters() as InputSchema.Obj
        assertFalse("culture" in schema.properties)
        val removed = listOf(tool).withTextGenerationTool(true, emptySet()) { error("Not invoked") }
        assertTrue(removed.isEmpty())
        assertTrue(listOf(tool).withTextGenerationTool(false, setOf("langgen")) { error("Not invoked") }.isEmpty())
    }

    @Test fun `enabled library keeps the original flat JSON execution shape`() = runBlocking {
        var engine: String? = null
        val tool = createTextGenerationTool(setOf("langgen")) {
            engine = it.engine
            buildJsonObject { put("items", buildJsonArray { add(buildJsonObject { put("text", "青岚") }) }) }
        }
        val output = tool.execute(buildJsonObject { put("engine", "langgen"); put("seed", "world.1"); put("purpose", "名字") }).single() as UIMessagePart.Text
        assertEquals("langgen", engine)
        assertEquals("ok", Json.parseToJsonElement(output.text).jsonObject["status"]!!.jsonPrimitive.content)
        assertTrue(output.text.contains("青岚"))
    }
}
