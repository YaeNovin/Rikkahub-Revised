package me.rerere.rikkahub.data.ai.tools

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.CreativeTextToolSettings
import me.rerere.rikkahub.data.render.RendererCatalog
import org.junit.Assert.*
import org.junit.Test

class CategorizedCapabilitiesToolsTest {
    @Test fun `local font styles are in text discovery and do not change global settings`() = runBlocking {
        val result = tools().query(TEXT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("renderer", "inline_font") })["rendering"]!!.jsonObject
        assertEquals("inline_font", result["renderers"]!!.jsonArray.single().jsonObject["id"]!!.jsonPrimitive.content)
        assertFalse(result["local_fonts"]!!.jsonObject["changes_global_settings"]!!.jsonPrimitive.boolean)
        assertFalse("local_fonts" in tools().query(IMAGE_CAPABILITIES_TOOL_NAME)["rendering"]!!.jsonObject)
    }
    private fun stub(name: String) = Tool(name, "test", execute = { error("Discovery must not execute $name") })
    private fun tools(config: CreativeTextToolSettings = CreativeTextToolSettings(), suggestions: ((Boolean) -> JsonObject)? = null): List<Tool> {
        val assistant = Assistant(enableImageGenerationTool = true, creativeTextTools = config)
        return listOf(stub(CHAT_IMAGE_TOOL_NAME), stub(INSPECT_GENERATED_IMAGE_TOOL_NAME), stub("ask_user"),
            stub("search_web"), stub("mcp__custom__lookup"))
            .withRenderingTools(true, traceryEnabled = config.tracery)
            .withTextGenerationTool(true, config.enabledLibraries()) { error("Discovery must not generate text") }
            .withSessionCapabilitiesTool(assistant, suggestionCapabilities = suggestions)
    }
    private suspend fun List<Tool>.query(name: String, input: JsonObject = buildJsonObject {}) =
        Json.parseToJsonElement((single { it.name == name }.execute(input).single() as UIMessagePart.Text).text).jsonObject

    @Test fun `registration declares four canonical category queries and no aggregate`() = runBlocking {
        val original = tools()
        val stale = RESERVED_CAPABILITY_TOOL_NAMES.map(::stub)
        val current = (original + stale).withSessionCapabilitiesTool(Assistant())
        assertFalse(current.any { it.name == SESSION_CAPABILITIES_TOOL_NAME })
        assertEquals(4, current.count { it.name in CAPABILITY_QUERY_TOOL_NAMES })
        assertEquals(current.size, current.map { it.name }.distinct().size)
        CapabilityCategory.entries.forEach { category ->
            assertEquals(category.id, current.query(category.queryTool)["category"]!!.jsonPrimitive.content)
        }
    }

    @Test fun `category responses contain only matching features and actual tool names`() = runBlocking {
        val current = tools()
        val image = current.query(IMAGE_CAPABILITIES_TOOL_NAME)
        val text = current.query(TEXT_CAPABILITIES_TOOL_NAME)
        val funText = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME)
        val other = current.query(OTHER_CAPABILITIES_TOOL_NAME)
        assertTrue("image_generation" in image)
        assertFalse("speech" in image || "creative_text" in image || "memory" in image)
        assertFalse("image_generation" in text || "creative_text" in text)
        assertTrue("creative_text" in funText)
        assertFalse("image_generation" in funText || "speech" in funText)
        assertTrue("ask_user" in other && "speech" in other && "memory" in other)
        assertFalse("rendering" in other || "creative_text" in other)
        val allNames = current.map { it.name }.toSet()
        val listed = listOf(image, text, funText, other).flatMap { it["availableTools"]!!.jsonArray.map { name -> name.jsonPrimitive.content } }.toSet()
        assertEquals(allNames, listed)
        assertTrue(other["availableTools"]!!.jsonArray.any { it.jsonPrimitive.content == "mcp__custom__lookup" })
        assertFalse(image["availableTools"]!!.toString().contains("lookup"))
    }

    @Test fun `renderer catalogs partition all formats and detail lookup respects categories`() = runBlocking {
        val current = tools()
        val all = listOf(IMAGE_CAPABILITIES_TOOL_NAME, TEXT_CAPABILITIES_TOOL_NAME, ENTERTAINMENT_CAPABILITIES_TOOL_NAME)
            .flatMap { query -> current.query(query)["rendering"]!!.jsonObject["renderers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content } }
        assertEquals(RendererCatalog.entries.map { it.id }.toSet(), all.toSet())
        assertEquals(all.size, all.distinct().size)
        val textQuery = current.query(TEXT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("renderer", "furigana") })
        val details = textQuery.getValue("rendering").jsonObject["renderers"]!!.jsonArray.single().jsonObject
        assertTrue("example" in details)
        assertTrue(runCatching { current.query(IMAGE_CAPABILITIES_TOOL_NAME, buildJsonObject { put("renderer", "furigana") }) }.isFailure)
    }

    @Test fun `unrelated queries do not build suggestion details and other flags are strict`() = runBlocking {
        var calls = 0
        val current = tools(suggestions = { details -> calls++; buildJsonObject { put("details", details) } })
        current.query(IMAGE_CAPABILITIES_TOOL_NAME)
        current.query(TEXT_CAPABILITIES_TOOL_NAME)
        current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME)
        assertEquals(0, calls)
        val other = current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("include_suggestion_details", true) })
        assertEquals(1, calls)
        assertTrue(other["chat_suggestions"]!!.jsonObject["details"]!!.jsonPrimitive.boolean)
        assertTrue(runCatching { current.query(OTHER_CAPABILITIES_TOOL_NAME, buildJsonObject { put("include_suggestion_details", "true") }) }.isFailure)
        assertTrue(runCatching { current.query(TEXT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("include_suggestion_details", true) }) }.isFailure)
    }

    @Test fun `entertainment manifest has ordered JSON and library-specific executable schemas`() = runBlocking {
        val contract = tools().query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME)["creative_text"]!!.jsonObject["contract"]!!.jsonObject
        assertEquals(listOf("tool", "description", "libraries", "other"), contract.keys.toList())
        assertEquals(GENERATE_TEXT_TOOL_NAME, contract["tool"]!!.jsonPrimitive.content)
        val libraries = contract["libraries"]!!.jsonObject
        assertEquals(CREATIVE_TEXT_LIBRARY_IDS, libraries.keys)
        libraries.forEach { (id, value) ->
            val schema = value.jsonObject["parameters"]!!.jsonObject
            assertEquals(creativeTextParameters(setOf(id)).properties, schema["properties"])
            val expected = listOf("engine", "seed", "purpose") + if (id == "tracery") listOf("grammar") else emptyList()
            assertEquals(expected, schema["required"]!!.jsonArray.map { it.jsonPrimitive.content })
        }
        assertFalse("culture" in libraries["langgen"]!!.jsonObject["parameters"]!!.jsonObject["properties"]!!.jsonObject)
        assertFalse("history" in libraries["lexicon"]!!.jsonObject["parameters"]!!.jsonObject["properties"]!!.jsonObject)
    }

    @Test fun `all toggle combinations affect registration schemas prompts and discovery`() = runBlocking {
        for (mask in 0..7) {
            val config = CreativeTextToolSettings(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0)
            val current = tools(config)
            val result = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME)["creative_text"]!!.jsonObject
            assertEquals(config.enabledLibraries().isNotEmpty(), result["enabled"]!!.jsonPrimitive.boolean)
            assertEquals(config.enabledLibraries().isNotEmpty(), current.any { it.name == GENERATE_TEXT_TOOL_NAME })
            CREATIVE_TEXT_LIBRARY_IDS.forEach { id ->
                assertEquals(id in config.enabledLibraries(), result["libraries"]!!.jsonObject[id]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)
            }
            if (config.enabledLibraries().isNotEmpty()) {
                val contract = result["contract"]!!.jsonObject
                assertEquals(config.enabledLibraries(), contract["libraries"]!!.jsonObject.keys)
                val generator = current.single { it.name == GENERATE_TEXT_TOOL_NAME }
                val prompt = Json.parseToJsonElement(generator.systemPrompt(me.rerere.ai.provider.Model(), emptyList())).jsonObject
                assertEquals(config.enabledLibraries(), prompt["libraries"]!!.jsonObject.keys)
            } else assertFalse("contract" in result)
        }
    }

    @Test fun `a disabled selected library has no schema and cannot bypass the switch via rendering`() = runBlocking {
        val current = tools(CreativeTextToolSettings(tracery = false))
        val query = current.query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME, buildJsonObject { put("library", "tracery") })
        val capability = query["creative_text"]!!.jsonObject
        assertFalse(capability["enabled"]!!.jsonPrimitive.boolean)
        assertFalse("contract" in capability)
        assertFalse(query["rendering"]!!.jsonObject["enabled"]!!.jsonPrimitive.boolean)
        val rejected = current.query(RENDER_CONTENT_TOOL_NAME, buildJsonObject {
            put("renderer", "tracery"); put("source", "deliberately invalid grammar")
        })
        assertEquals("renderer_disabled", rejected["code"]!!.jsonPrimitive.content)
        val list = current.query(LIST_RENDERERS_TOOL_NAME, buildJsonObject { put("renderer", "tracery") })
        assertFalse(list["renderers"]!!.jsonArray.single().jsonObject["enabled"]!!.jsonPrimitive.boolean)
    }

    @Test fun `JSON descriptions explain tool library and all nested parameter fields`() = runBlocking {
        val contract = tools().query(ENTERTAINMENT_CAPABILITIES_TOOL_NAME)["creative_text"]!!.jsonObject["contract"]!!.jsonObject
        assertEquals(CREATIVE_TEXT_TOOL_DESCRIPTION, contract["description"]!!.jsonPrimitive.content)
        fun described(schema: JsonObject) {
            assertTrue(schema["description"]!!.jsonPrimitive.content.isNotBlank())
            (schema["properties"] as? JsonObject)?.values?.forEach { described(it.jsonObject) }
            (schema["items"] as? JsonObject)?.let(::described)
        }
        contract["libraries"]!!.jsonObject.forEach { (id, value) ->
            assertEquals(creativeTextLibraryDescription(id), value.jsonObject["description"]!!.jsonPrimitive.content)
            described(value.jsonObject["parameters"]!!.jsonObject)
        }
        val compact = creativeTextToolManifest(setOf("langgen"), includeParameters = false)
        assertTrue(compact["libraries"]!!.jsonObject["langgen"]!!.jsonObject["parameters"]!!.jsonObject["description"]!!.jsonPrimitive.content.isNotBlank())
    }

    @Test fun `category tool descriptions mirror declarations and blank provider text gets an explicit fallback`() = runBlocking {
        val original = Tool("mcp__example__opaque", "   ", execute = { error("Must not run") })
        val documented = Tool("mcp__example__documented", "Look up a supplied fixture identifier.", execute = { error("Must not run") })
        val current = (tools() + original + documented).withSessionCapabilitiesTool(Assistant())
        val query = current.query(OTHER_CAPABILITIES_TOOL_NAME)
        val entries = query["tools"]!!.jsonArray.map { it.jsonObject }
        assertEquals(query["availableTools"]!!.jsonArray.map { it.jsonPrimitive.content }, entries.map { it["name"]!!.jsonPrimitive.content })
        entries.forEach { entry ->
            val tool = current.single { it.name == entry["name"]!!.jsonPrimitive.content }
            assertEquals(tool.description, entry["description"]!!.jsonPrimitive.content)
            assertTrue(tool.description.isNotBlank())
        }
        assertEquals("   ", original.description)
        assertEquals(documented.description, current.single { it.name == documented.name }.description)
        assertTrue(current.single { it.name == original.name }.description.contains("without a purpose description"))
        assertFalse(query.toString().contains("api_key"))
    }
}
