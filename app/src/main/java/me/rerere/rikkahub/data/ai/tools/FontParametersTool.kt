package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.render.LocalFontStyles

internal const val FONT_PARAMETERS_TOOL_NAME = "get_font_parameters"

internal fun fontParameterIndex(): JsonObject = buildJsonObject {
    put("query_tool", FONT_PARAMETERS_TOOL_NAME)
    put("changes_global_settings", false); put("external_fonts", false)
    put("fonts", buildJsonArray { LocalFontStyles.registry.available.forEach { font -> add(buildJsonObject {
        put("id", font.id); put("version", font.version); put("description", font.description)
    }) } })
}

internal fun fontParametersTool() = Tool(
    name = FONT_PARAMETERS_TOOL_NAME,
    description = "Discover installed font IDs, or use id for one font's syntax, language and glyph rules. No selector returns only a compact index; does not change global fonts.",
    parameters = { InputSchema.Obj(buildJsonObject {
        put("id", buildJsonObject { put("type", "string"); put("description", "Optional concrete installed font ID from the index.") })
    }) },
    execute = { input ->
        val args = toolArguments(input, setOf("id"))
        val id = args["id"]?.let { require(it is JsonPrimitive && it.isString) { "id must be text" }; it.content }
        val snapshot = LocalFontStyles.registry
        val font = id?.let(snapshot::resolve)
        val result = when {
            id == null -> fontParameterIndex()
            font == null -> buildJsonObject { put("id", id); put("enabled", false); put("status", "unavailable") }
            else -> JsonObject(LocalFontStyles.capabilities(snapshot).let { contract ->
                contract + ("fonts" to JsonArray(contract.getValue("fonts").jsonArray.filter { it.jsonObject["id"]?.jsonPrimitive?.content == font.id })) +
                    ("usage" to JsonPrimitive(LocalFontStyles.modelGuidance))
            })
        }
        listOf(UIMessagePart.Text(result.toString()))
    },
)
