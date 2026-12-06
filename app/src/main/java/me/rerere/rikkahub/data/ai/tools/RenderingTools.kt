package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.render.RendererCatalog
import me.rerere.rikkahub.data.render.RendererSpec
import me.rerere.rikkahub.data.render.compileDeclarativeRenderSpec
import me.rerere.rikkahub.data.render.isDeclarativeRenderer
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import me.rerere.rikkahub.data.render.linguisticRendererIds
import me.rerere.rikkahub.data.render.compileLinguisticSpec

internal const val LIST_RENDERERS_TOOL_NAME = "list_renderers"
internal const val RENDER_CONTENT_TOOL_NAME = "render_content"
internal data class RenderRequest(val renderer: RendererSpec, val source: String, val language: String)

internal fun parseRenderRequest(input: JsonElement): RenderRequest {
    val fields = toolArguments(input, setOf("renderer", "source", "language"))
    fun text(name: String): String? = (fields[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val renderer = RendererCatalog.find(text("renderer") ?: error("renderer must be a string"))
        ?: error("Unknown renderer; call list_renderers")
    val source = text("source") ?: error("source must be a string")
    require(source.isNotBlank()) { "source must not be blank" }
    require(source.length <= renderer.maxChars) { "Source exceeds ${renderer.maxChars} characters; split the content" }
    if (isDeclarativeRenderer(renderer.id)) compileDeclarativeRenderSpec(renderer.id, source)
    if (renderer.id in linguisticRendererIds) compileLinguisticSpec(renderer.id, source)
    if (renderer.id in me.rerere.rikkahub.data.render.scientificRendererIds) me.rerere.rikkahub.data.render.compileScientificSpec(renderer.id, source)
    if (renderer.id in me.rerere.rikkahub.data.render.entertainmentRendererIds) me.rerere.rikkahub.data.render.compileEntertainmentSpec(renderer.id, source)
    if (renderer.id == "tracery") me.rerere.rikkahub.data.render.compileTracerySpec(source)
    if (renderer.id == "annotated_text") require(
        me.rerere.rikkahub.ui.components.richtext.protectAcademicProse(source) != source
    ) { "Provide complete ruby, ipa, vertical, app, choice, note or syntax-tree markup; call list_renderers for the subset" }
    if (renderer.id == "inline_font") {
        val offsets = me.rerere.rikkahub.ui.components.richtext.localFontTagOffsets(source)
        val requested = me.rerere.rikkahub.ui.components.richtext.localFontOpening.findAll(source)
            .filter { it.range.first in offsets }.toList()
        val document = me.rerere.rikkahub.ui.components.richtext.buildMarkdownDocument(source)
        val sanitized = org.jsoup.Jsoup.parseBodyFragment(me.rerere.rikkahub.ui.components.richtext.academicProseHtml(
            document.body().childNodes(), LinguisticRenderingSettings(), true))
        require(requested.isNotEmpty() && sanitized.select("[data-font]").size == requested.size) {
            "Use complete installed-font spans containing plain text only. Chinese fonts require lang=\"zh-Hans\" or lang=\"zh-Hant\"; Japanese fonts require lang=\"ja\". Keep formatting, code, math and Emoji outside the spans."
        }
    }
    if (renderer.id in setOf("musicxml", "mei")) me.rerere.rikkahub.data.render.ScoreDocuments.parseXml(source, renderer.id)
    fields["language"]?.let { require(it is JsonPrimitive && it.isString) { "language must be a string" } }
    require("language" !in fields || renderer.id == "code") { "language is only supported by the code renderer" }
    val language = text("language") ?: "plaintext"
    require(language.length <= 64 && language.all { it.isLetterOrDigit() || it in "_+-.#" }) { "Invalid code language" }
    return RenderRequest(renderer, source, language)
}

internal fun List<Tool>.withRenderingTools(enabled: Boolean, linguistic: LinguisticRenderingSettings = LinguisticRenderingSettings(), meiEnabled: Boolean = true, traceryEnabled: Boolean = true, entertainmentEnabled: Boolean = true): List<Tool> =
    filterNot { it.name in setOf(LIST_RENDERERS_TOOL_NAME, RENDER_CONTENT_TOOL_NAME, FONT_PARAMETERS_TOOL_NAME) } +
        if (enabled) createRenderingTools(linguistic, meiEnabled, traceryEnabled, entertainmentEnabled) else emptyList()

internal fun createRenderingTools(linguistic: LinguisticRenderingSettings = LinguisticRenderingSettings(), meiEnabled: Boolean = true, traceryEnabled: Boolean = true, entertainmentEnabled: Boolean = true): List<Tool> = listOf(
    Tool(
        name = LIST_RENDERERS_TOOL_NAME,
        description = "Look up Android renderer formats, aliases, limits and examples. Query get_image_capabilities, get_text_capabilities or get_entertainment_capabilities for current category availability. Pass renderer for format details; omit for a paged format catalog (default 6, max 12). Does not execute code or change settings.",
        parameters = { InputSchema.Obj(buildJsonObject {
            put("renderer", buildJsonObject { put("type", "string"); put("description", "Optional renderer id/alias; use alone for details.") })
            put("offset", buildJsonObject { put("type", "integer"); put("minimum", 0); put("description", "Directory offset; default 0.") })
            put("limit", buildJsonObject { put("type", "integer"); put("minimum", 1); put("maximum", 12); put("description", "Page size; default 6.") })
        }) },
        execute = { input ->
            val payload = try {
                val fields = toolArguments(input, setOf("renderer", "offset", "limit"))
                val name = fields["renderer"]?.let {
                    require(it is JsonPrimitive && it.isString) { "renderer must be a string" }
                    it.content
                }
                val spec = name?.let { RendererCatalog.find(it) ?: error("Unknown renderer; omit renderer to list the catalog") }
                fun integer(key: String, default: Int) = fields[key]?.let {
                    require(it is JsonPrimitive && !it.isString && it.intOrNull != null) { "$key must be integer" }; it.int
                } ?: default
                val offset = integer("offset", 0); val limit = integer("limit", 6)
                require(offset >= 0 && limit in 1..12) { "Invalid page bounds" }
                require(spec == null || fields.size == 1) { "Use renderer alone" }
                buildJsonObject {
                    put("platform", "android_chat")
                    put("catalog_version", RendererCatalog.version)
                    put("snapshot_scope", "current_request")
                    if (spec?.id == "inline_font" && linguistic.enabled("inline_font")) put("local_fonts", fontParameterIndex())
                    put("render_tool", RENDER_CONTENT_TOOL_NAME)
                    if (spec == null) {
                        put("total", RendererCatalog.entries.size)
                        if (offset.toLong() + limit < RendererCatalog.entries.size) put("next_offset", offset + limit)
                    }
                    put("renderers", buildJsonArray {
                        (spec?.let(::listOf) ?: RendererCatalog.entries.drop(offset).take(limit)).forEach { renderer ->
                            add(rendererCapability(renderer, rendererEnabled(renderer, linguistic, meiEnabled, traceryEnabled, entertainmentEnabled), spec != null))
                        }
                    })
                }
            } catch (error: IllegalArgumentException) {
                buildJsonObject { put("status", "error"); put("error", error.message ?: "Invalid renderer query") }
            } catch (error: IllegalStateException) {
                buildJsonObject { put("status", "error"); put("error", error.message ?: "Invalid renderer query") }
            }
            listOf(UIMessagePart.Text(payload.toString()))
        },
    ),
    fontParametersTool(),
    Tool(
        name = RENDER_CONTENT_TOOL_NAME,
        description = "Submit a visual/text artifact for Android chat display using an existing renderer. Call list_renderers for formats. Do not wrap source in code fences. This is not code execution or image generation; acceptance is not proof of successful device rendering. HTML stays source-only until the user opens a static preview.",
        parameters = { InputSchema.Obj(buildJsonObject {
            put("renderer", buildJsonObject { put("type", "string"); put("description", "Renderer id or alias from list_renderers.") })
            put("source", buildJsonObject { put("type", "string"); put("description", "Raw renderer source, within the listed length limit.") })
            put("language", buildJsonObject { put("type", "string"); put("description", "Syntax language for the code renderer only; default plaintext.") })
        }, required = listOf("renderer", "source")) },
        execute = { input ->
            val rendererName = ((input as? JsonObject)?.get("renderer") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (rendererName?.let(RendererCatalog::find)?.let {
                    !rendererEnabled(it, linguistic, meiEnabled, traceryEnabled, entertainmentEnabled)
                } == true) {
                return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                    put("status", "error"); put("code", "renderer_disabled")
                    put("error", "Renderer disabled by user; use readable plain text.")
                }.toString()))
            }
            val request = runCatching { parseRenderRequest(input) }
            listOf(UIMessagePart.Text(buildJsonObject {
                request.fold(onSuccess = { value ->
                    put("status", "accepted"); put("renderer", value.renderer.id)
                    put("display", if (value.renderer.automatic) "chat_preview" else "manual_static_preview")
                    put("source_chars", value.source.length)
                    put("runtime_verified", false)
                }, onFailure = { error -> put("status", "error"); put("error", error.message ?: "Invalid renderer input") })
            }.toString()))
        },
    ),
)

/** Detailed display rules are returned only after a model selects a format. */
internal fun rendererUsageGuidance(renderer: RendererSpec): String = when (renderer.id) {
    "inline_font" -> "" // Already present in format notes; avoid duplicating the same contract.
    "annotated_text", "ruby", "ipa" -> "Inline pronunciation needs no fences: use <ruby>base<rt>reading</rt></ruby> or <ipa>transcription</ipa> (shown /…/). Preserve archaic kana and symbols; do not invent readings. Use only the restricted markup in the format notes. This is display, not linguistic analysis or speech synthesis."
    "latex" -> "Render only explicit formula spans using LaTeX delimiters. Keep adjacent prose outside formulas; use \\ce{…} for chemistry."
    "abc", "jianpu", "musicxml", "mei" -> "Scores support pagination and whole-score PDF export. Follow the selected format's limits and example."
    else -> ""
}
