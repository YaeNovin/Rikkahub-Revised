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
    val fields = input as? JsonObject ?: error("Expected an object")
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
    val language = text("language") ?: "plaintext"
    require(language.length <= 64 && language.all { it.isLetterOrDigit() || it in "_+-.#" }) { "Invalid code language" }
    return RenderRequest(renderer, source, language)
}

internal fun List<Tool>.withRenderingTools(enabled: Boolean, linguistic: LinguisticRenderingSettings = LinguisticRenderingSettings(), meiEnabled: Boolean = true, traceryEnabled: Boolean = true, entertainmentEnabled: Boolean = true): List<Tool> =
    filterNot { it.name in setOf(LIST_RENDERERS_TOOL_NAME, RENDER_CONTENT_TOOL_NAME) } +
        if (enabled) createRenderingTools(linguistic, meiEnabled, traceryEnabled, entertainmentEnabled) else emptyList()

internal fun createRenderingTools(linguistic: LinguisticRenderingSettings = LinguisticRenderingSettings(), meiEnabled: Boolean = true, traceryEnabled: Boolean = true, entertainmentEnabled: Boolean = true): List<Tool> = listOf(
    Tool(
        name = LIST_RENDERERS_TOOL_NAME,
        description = "Look up Android renderer formats, aliases, limits and examples. Query get_image_capabilities, get_text_capabilities or get_entertainment_capabilities for current category availability. Pass renderer for format details; omit for a compact format catalog. Does not execute code or change settings.",
        parameters = { InputSchema.Obj(buildJsonObject {
            put("renderer", buildJsonObject { put("type", "string"); put("description", "Optional renderer id/alias; omit for compact catalog.") })
        }) },
        systemPrompt = { _, messages ->
            val stale = messages.flatMap { it.getTools() }.filter { it.toolName == LIST_RENDERERS_TOOL_NAME && it.isExecuted }
                .any { tool -> tool.output.filterIsInstance<UIMessagePart.Text>().none { text ->
                    runCatching { Json.parseToJsonElement(text.text).jsonObject["catalog_version"]?.jsonPrimitive?.intOrNull == RendererCatalog.version }.getOrDefault(false)
                } }
            val refresh = if (stale) "The current renderer catalog version is ${RendererCatalog.version}. Older list_renderers results may omit supported renderers; query list_renderers again before claiming a renderer is unavailable. " else ""
            (if(entertainmentEnabled) "Offline entertainment renderers astrology, bazi and zodiac_daily are available. Query get_entertainment_capabilities for calculation tools and list_renderers for strict JSON input; do not invent birth data. " else "Entertainment chart previews are disabled; use readable text. ") + refresh + me.rerere.rikkahub.data.render.LocalFontStyles.modelGuidance + " " + (if (meiEnabled) "" else "MEI preview is disabled by the user; use readable plain text. ") +
                (if (traceryEnabled) "" else "Tracery tool generation is disabled for this assistant; do not invoke it. ") +
                if ((linguisticRendererIds + "annotated_text").all(linguistic::enabled)) "" else "Current linguistic renderers: " + (linguisticRendererIds + "annotated_text").joinToString { "$it=${linguistic.enabled(it)}" } +
                ". Use list_renderers for input schemas before render_content; false means disabled by the user, use readable plain text instead."
        },
        execute = { input ->
            val field = (input as? JsonObject)?.get("renderer")
            val name = (field as? JsonPrimitive)?.takeIf { it.isString }?.content
            val spec = name?.let(RendererCatalog::find)
            val payload = if (field != null && spec == null) {
                buildJsonObject { put("status", "error"); put("error", "Unknown renderer; omit renderer to list the catalog") }
            } else buildJsonObject {
                put("platform", "android_chat")
                put("catalog_version", RendererCatalog.version)
                put("snapshot_scope", "current_request")
                if (spec == null || spec.id == "inline_font") put("local_fonts", me.rerere.rikkahub.data.render.LocalFontStyles.capabilities())
                put("render_tool", RENDER_CONTENT_TOOL_NAME)
                put("renderers", buildJsonArray {
                    (spec?.let(::listOf) ?: RendererCatalog.entries).forEach { renderer -> add(buildJsonObject {
                        put("id", renderer.id); put("name", renderer.title)
                        put("description", "Display ${renderer.title} using ${renderer.format}.")
                        val enabled = linguistic.enabled(renderer.id) && (renderer.id != "mei" || meiEnabled) && (renderer.id != "tracery" || traceryEnabled) && (renderer.id !in me.rerere.rikkahub.data.render.entertainmentRendererIds || entertainmentEnabled)
                        put("enabled", enabled)
                        put("format", renderer.format); put("automatic_preview", renderer.automatic && enabled)
                        if(enabled && renderer.id in me.rerere.rikkahub.data.render.entertainmentRendererIds) put("input_schema",me.rerere.rikkahub.data.render.entertainmentInputSchema(renderer.id))
                        if (!enabled) put("status", "disabled_by_user")
                        if (spec != null && enabled) {
                            put("aliases", buildJsonArray { renderer.aliases.forEach(::add) })
                            put("max_source_chars", renderer.maxChars)
                            put("example", renderer.example); put("notes", renderer.notes)
                        }
                    }) }
                })
            }
            listOf(UIMessagePart.Text(payload.toString()))
        },
    ),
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
            if (!traceryEnabled && rendererName?.let(RendererCatalog::find)?.id == "tracery") {
                return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                    put("status", "error"); put("code", "renderer_disabled")
                    put("error", "Tracery tool generation is disabled for this assistant; use readable plain text.")
                }.toString()))
            }
            val request = runCatching { parseRenderRequest(input) }
            listOf(UIMessagePart.Text(buildJsonObject {
                request.fold(onSuccess = { value ->
                    if (!linguistic.enabled(value.renderer.id) || value.renderer.id == "mei" && !meiEnabled || value.renderer.id in me.rerere.rikkahub.data.render.entertainmentRendererIds && !entertainmentEnabled) {
                        put("status", "error"); put("code", "renderer_disabled"); put("error", "Renderer disabled by user; use readable plain text")
                        return@fold
                    }
                    put("status", "accepted"); put("renderer", value.renderer.id)
                    put("display", if (value.renderer.automatic) "chat_preview" else "manual_static_preview")
                    put("source_chars", value.source.length)
                    put("runtime_verified", false)
                }, onFailure = { error -> put("status", "error"); put("error", error.message ?: "Invalid renderer input") })
            }.toString()))
        },
    ),
)
