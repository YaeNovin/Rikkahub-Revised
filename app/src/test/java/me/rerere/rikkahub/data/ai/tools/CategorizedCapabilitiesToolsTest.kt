package me.rerere.rikkahub.data.ai.tools

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.*
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.render.RendererCatalog
import org.junit.Assert.*
import org.junit.Test

class CategorizedCapabilitiesToolsTest {
    private fun stub(name: String) = Tool(name, "Purpose of $name", execute = { error("Discovery cannot execute $name") })
    private fun tools(config: CreativeTextToolSettings = CreativeTextToolSettings(), suggestions: ((Boolean) -> JsonObject)? = null) =
        listOf(stub(CHAT_IMAGE_TOOL_NAME), stub(INSPECT_GENERATED_IMAGE_TOOL_NAME), stub("ask_user"), stub("search_web"), stub("mcp__fixture__lookup"))
            .withRenderingTools(true, traceryEnabled = config.tracery)
            .withTextGenerationTool(true, config.enabledLibraries()) { error("No generation during discovery") }
            .withSessionCapabilitiesTool(Assistant(creativeTextTools = config), suggestionCapabilities = suggestions)
    private suspend fun List<Tool>.query(name: String, input: JsonObject = buildJsonObject {}) =
        Json.parseToJsonElement((single { it.name == name }.execute(input).single() as UIMessagePart.Text).text).jsonObject
    private suspend fun List<Tool>.directory(query: String, section: String): List<JsonObject> {
        var offset = 0; val result = mutableListOf<JsonObject>()
        do {
            val response = this.query(query, buildJsonObject { put("section", section); put("offset", offset); put("limit", 3) })
            val page = if (section == "renderers") response.getValue("rendering").jsonObject else response
            assertTrue(page.getValue(section).jsonArray.size <= 3)
            result += page.getValue(section).jsonArray.map { it.jsonObject }
            offset = page["next_offset"]?.jsonPrimitive?.int ?: -1
        } while (offset >= 0)
        return result
    }

    @Test fun `default queries are small indexes and declare four canonical category tools`() = runBlocking {
        val current = tools()
        assertEquals(4, current.count { it.name in CAPABILITY_QUERY_TOOL_NAMES })
        assertFalse(current.any { it.name == SESSION_CAPABILITIES_TOOL_NAME })
        CapabilityCategory.entries.forEach { category ->
            val index = current.query(category.queryTool)
            assertEquals(category.id, index["category"]!!.jsonPrimitive.content)
            assertTrue(index.toString().length < 800)
            assertFalse(index.keys.any { it in setOf("rendering", "tools", "speech", "creative_text", "parameters") })
        }
    }

    @Test fun `paged directories cover actual declarations and every renderer once`() = runBlocking {
        val current = tools()
        val names = CapabilityCategory.entries.flatMap { category -> current.directory(category.queryTool, "tools").map { it["name"]!!.jsonPrimitive.content } }.toSet()
        assertEquals(current.map { it.name }.toSet(), names)
        val formats = CapabilityCategory.entries.filterNot { it == CapabilityCategory.OTHER }.flatMap {
            current.directory(it.queryTool, "renderers").map { item -> item["id"]!!.jsonPrimitive.content }
        }
        assertEquals(RendererCatalog.entries.map { it.id }.toSet(), formats.toSet())
        assertEquals(formats.size, formats.distinct().size)
        assertFalse(current.directory(IMAGE_CAPABILITIES_TOOL_NAME, "tools").any { it["name"]!!.jsonPrimitive.content.contains("lookup") })
    }

    @Test fun `tool lookup returns names first and schema or usage only when explicitly selected`() = runBlocking {
        var reads = 0
        val schema = InputSchema.Obj(buildJsonObject { put("query", buildJsonObject { put("type", "string") }) }, listOf("query"))
        val target = Tool("mcp__fixture__lookup", "Look up fixture data", parameters = { schema },
            systemPrompt = { model, _ -> reads++; "Usage for ${model.modelId}" }, needsApproval = { error("No approval") }, execute = { error("No execution") })
        val current = listOf(target).withSessionCapabilitiesTool(Assistant(), model = Model(modelId = "request-model"))
        val index = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", target.name) })
        assertTrue("required" in index && "optional" in index); assertFalse("parameters" in index || "usage" in index); assertEquals(0, reads)
        val field = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", target.name); put("parameter", "query") })
        assertEquals(schema.properties["query"], field["schema"]); assertTrue(field["required"]!!.jsonPrimitive.boolean)
        val parameters = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", target.name); put("section", "parameters") })
        assertEquals(schema.properties, parameters["parameters"]!!.jsonObject["properties"])
        val usage = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", target.name); put("section", "usage") })
        assertEquals("Usage for request-model", usage["usage"]!!.jsonPrimitive.content); assertEquals(1, reads)
        assertFalse(current.query(IMAGE_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", target.name) })["available"]!!.jsonPrimitive.boolean)
    }

    @Test fun `self inspection returns the current schema without recursive calls`() = runBlocking {
        val current = tools()
        CapabilityCategory.entries.forEach { category ->
            val own = current.single { it.name == category.queryTool }
            val response = current.query(category.queryTool, buildJsonObject { put("tool", own.name); put("section", "parameters") })
            assertEquals((own.parameters() as InputSchema.Obj).properties, response["parameters"]!!.jsonObject["properties"])
        }
    }

    @Test fun `specific feature query never expands or evaluates other features`() = runBlocking {
        var calls = 0
        val current = tools(suggestions = { details -> calls++; buildJsonObject { put("details", details) } })
        current.query(OTHER_CAPABILITIES_TOOL_NAME)
        val memory = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("feature", "memory") })
        assertTrue("memory" in memory); assertFalse("speech" in memory || "chat_suggestions" in memory); assertEquals(0, calls)
        val suggestions = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("feature", "chat_suggestions"); put("details", true) })
        assertEquals(1, calls); assertTrue(suggestions["chat_suggestions"]!!.jsonObject["details"]!!.jsonPrimitive.boolean)
    }

    @Test fun `library index rules presentation and individual parameter schema are separate`() = runBlocking {
        val current = tools()
        for (library in CREATIVE_TEXT_LIBRARY_IDS) {
            val index = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("library", library) })["creative_text"]!!.jsonObject
            assertFalse(index.keys.any { it in setOf("parameters", "contract", "rules", "presentation") })
            val parameter = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("library", library); put("parameter", "seed") })["creative_text"]!!.jsonObject
            assertEquals(creativeTextParameters(setOf(library)).properties["seed"], parameter["schema"])
            val schema = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("library", library); put("section", "parameters") })["creative_text"]!!.jsonObject["parameters"]!!.jsonObject
            assertEquals(creativeTextParameters(setOf(library)).properties, schema["properties"])
            val presentation = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("library", library); put("section", "presentation") })
            assertTrue(presentation.toString().contains("immediately sends")); assertFalse(presentation.toString().contains("properties"))
        }
    }

    @Test fun `all library toggles control actual tools and query schemas`() = runBlocking {
        for (mask in 0..7) {
            val config = CreativeTextToolSettings(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0)
            val current = tools(config)
            assertEquals(config.enabledLibraries().isNotEmpty(), current.any { it.name == GENERATE_TEXT_TOOL_NAME })
            for (id in CREATIVE_TEXT_LIBRARY_IDS) {
                val selected = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("library", id); put("section", "parameters") })["creative_text"]!!.jsonObject
                assertEquals(id in config.enabledLibraries(), selected["enabled"]!!.jsonPrimitive.boolean)
                assertEquals(id in config.enabledLibraries(), "parameters" in selected)
            }
        }
    }

    @Test fun `disabled library cannot bypass settings through a renderer`() = runBlocking {
        val current = tools(CreativeTextToolSettings(tracery = false))
        val rejected = current.query(RENDER_CONTENT_TOOL_NAME, buildJsonObject { put("renderer", "tracery"); put("source", "bad grammar") })
        assertEquals("renderer_disabled", rejected["code"]!!.jsonPrimitive.content)
        val format = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("renderer", "tracery") })["rendering"]!!.jsonObject
        assertFalse(format["enabled"]!!.jsonPrimitive.boolean)
        assertFalse("example" in format["renderers"]!!.jsonArray.single().jsonObject)
    }

    @Test fun `one renderer uses the same contract in both discovery routes`() = runBlocking {
        val current = tools()
        for ((query, id) in listOf(TEXT_CAPABILITIES_TOOL_NAME to "inline_font", IMAGE_CAPABILITIES_TOOL_NAME to "svg", ENTERTAINMENT_CAPABILITIES_TOOL_NAME to "bazi")) {
            val selected = current.query(query, buildJsonObject { put("renderer", id) })
            val direct = current.query(LIST_RENDERERS_TOOL_NAME, buildJsonObject { put("renderer", id) })
            assertEquals(direct["renderers"], selected["rendering"]!!.jsonObject["renderers"])
            assertFalse(selected.keys.any { it in setOf("tools", "calculators", "creative_text") })
        }
    }

    @Test fun `fonts are indexed separately and only one font expands glyph rules`() = runBlocking {
        val current = tools()
        val index = current.query(FONT_PARAMETERS_TOOL_NAME)
        assertTrue(index["fonts"]!!.jsonArray.size > 1); assertFalse(index.toString().contains("glyph_policy"))
        val single = current.query(FONT_PARAMETERS_TOOL_NAME, buildJsonObject { put("id", "klee-one") })
        assertEquals("klee-one", single["fonts"]!!.jsonArray.single().jsonObject["id"]!!.jsonPrimitive.content)
        assertTrue("glyph_policy" in single); assertFalse(single["fonts"]!!.jsonArray.single().jsonObject.containsKey("name"))
        assertFalse(current.query(FONT_PARAMETERS_TOOL_NAME, buildJsonObject { put("id", "not-installed") })["enabled"]!!.jsonPrimitive.boolean)
    }

    @Test fun `invalid selectors and unbounded pages are rejected`() = runBlocking {
        val current = tools()
        val invalid = listOf(buildJsonObject { put("tool", "ask_user"); put("renderer", "svg") }, buildJsonObject { put("limit", 13); put("section", "tools") },
            buildJsonObject { put("parameter", "seed") }, buildJsonObject { put("feature", "memory"); put("details", "true") },
            buildJsonObject { put("renderer", "svg"); put("offset", 0) }, buildJsonObject { put("unknown", true) })
        for (args in invalid) assertTrue(runCatching { current.query(OTHER_CAPABILITIES_TOOL_NAME, args) }.isFailure)
        assertTrue(runCatching { current.query(TEXT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("renderer", "svg") }) }.isFailure)
    }

    @Test fun `TTS directory is small while explicit speech details preserve the full contract`() = runBlocking {
        val provider = me.rerere.tts.provider.TTSProviderSetting.MiniMax(model = "speech-2.8-turbo")
        val speech = me.rerere.rikkahub.data.ai.tools.local.createTextToSpeechTool(provider, { provider }) { _, _ -> error("No playback") }
        val contract = Json.parseToJsonElement(speech.systemPrompt(Model(), emptyList())).jsonObject
        val current = listOf(speech).withSessionCapabilitiesTool(Assistant(), speechCapabilities = contract)
        val small = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("feature", "speech") })["speech"]!!.jsonObject
        assertEquals(setOf("enabled", "tool", "provider", "model"), small.keys)
        val full = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("feature", "speech"); put("details", true) })
        assertEquals(contract, full["speech"])
    }

    @Test fun `blank MCP descriptions get a useful fallback without changing known definitions`() = runBlocking {
        val opaque = Tool("mcp__fixture__opaque", " ", execute = { error("No execution") })
        val current = (tools() + opaque).withSessionCapabilitiesTool(Assistant())
        val declared = current.single { it.name == opaque.name }
        assertTrue(declared.description.contains("without a purpose description")); assertEquals(" ", opaque.description)
        val details = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("tool", opaque.name) })
        assertEquals(declared.description, details["description"]!!.jsonPrimitive.content)
    }
}
