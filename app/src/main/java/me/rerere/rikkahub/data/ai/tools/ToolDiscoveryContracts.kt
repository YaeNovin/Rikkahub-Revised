package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.render.*

internal fun toolArguments(input: JsonElement, allowed: Set<String>): JsonObject {
    val fields = input as? JsonObject ?: error("Expected a JSON object")
    require(fields.keys.all { it in allowed }) { "Unknown parameter: ${(fields.keys - allowed).sorted().joinToString()}" }
    return fields
}

internal fun rendererEnabled(
    renderer: RendererSpec,
    linguistic: LinguisticRenderingSettings,
    mei: Boolean,
    tracery: Boolean,
    entertainment: Boolean,
): Boolean = linguistic.enabled(renderer.id) && (renderer.id != "mei" || mei) &&
    (renderer.id != "tracery" || tracery) && (renderer.id !in entertainmentRendererIds || entertainment)

/** One format contract for both discovery routes; never duplicate canonical IDs
 * as aliases or repeat the format string inside the purpose description. */
internal fun rendererCapability(renderer: RendererSpec, enabled: Boolean, details: Boolean): JsonObject = buildJsonObject {
    put("id", renderer.id)
    put("description", "Display ${renderer.title}.")
    put("enabled", enabled)
    put("format", renderer.format)
    put("automatic_preview", renderer.automatic && enabled)
    if (!enabled) put("status", "disabled_by_user")
    if (details && enabled) {
        val aliases = renderer.aliases.filterNot { it == renderer.id }
        if (aliases.isNotEmpty()) put("aliases", JsonArray(aliases.map(::JsonPrimitive)))
        put("max_source_chars", renderer.maxChars)
        put("example", renderer.example)
        if (renderer.id == "inline_font") put("notes", "Use get_font_parameters(id=FONT_ID) for syntax, language and glyph rules; changes are local, never global settings.")
        else if (renderer.notes.isNotBlank()) put("notes", renderer.notes)
        rendererUsageGuidance(renderer).takeIf(String::isNotBlank)?.let { put("usage", it) }
        if (renderer.id in entertainmentRendererIds) put("input_schema", entertainmentInputSchema(renderer.id))
    }
}
