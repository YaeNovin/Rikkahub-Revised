package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import me.rerere.rikkahub.data.render.RendererCatalog
import me.rerere.rikkahub.data.render.RendererSpec
import me.rerere.rikkahub.data.render.linguisticRendererIds

internal const val IMAGE_CAPABILITIES_TOOL_NAME = "get_image_capabilities"
internal const val TEXT_CAPABILITIES_TOOL_NAME = "get_text_capabilities"
internal const val ENTERTAINMENT_CAPABILITIES_TOOL_NAME = "get_entertainment_capabilities"
internal const val OTHER_CAPABILITIES_TOOL_NAME = "get_other_capabilities"

internal enum class CapabilityCategory(val id: String, val queryTool: String) {
    IMAGE("image", IMAGE_CAPABILITIES_TOOL_NAME),
    TEXT("text", TEXT_CAPABILITIES_TOOL_NAME),
    ENTERTAINMENT("entertainment", ENTERTAINMENT_CAPABILITIES_TOOL_NAME),
    OTHER("other", OTHER_CAPABILITIES_TOOL_NAME),
}

internal val CAPABILITY_QUERY_TOOL_NAMES = CapabilityCategory.entries.map { it.queryTool }.toSet()
internal val CURRENT_CAPABILITY_TOOL_NAMES = CAPABILITY_QUERY_TOOL_NAMES + LIST_RENDERERS_TOOL_NAME
internal val RESERVED_CAPABILITY_TOOL_NAMES = CAPABILITY_QUERY_TOOL_NAMES + SESSION_CAPABILITIES_TOOL_NAME

internal fun missingToolDescription(name: String): String =
    "The provider declared tool $name without a purpose description. Inspect its current parameter schema and use only documented operations; do not infer capabilities or side effects from the name."

private fun rendererCategory(renderer: RendererSpec): CapabilityCategory = when (renderer.id) {
    "tracery", in me.rerere.rikkahub.data.render.entertainmentRendererIds -> CapabilityCategory.ENTERTAINMENT
    in linguisticRendererIds + setOf("annotated_text", "inline_font", "markdown", "latex", "code", "diff", "terminal") -> CapabilityCategory.TEXT
    else -> CapabilityCategory.IMAGE
}

internal fun categorizedToolNames(names: List<String>, category: CapabilityCategory, traceryEnabled: Boolean): List<String> =
    names.filter { name -> when (name) {
        in CAPABILITY_QUERY_TOOL_NAMES -> name == category.queryTool
        CHAT_IMAGE_TOOL_NAME, INSPECT_GENERATED_IMAGE_TOOL_NAME -> category == CapabilityCategory.IMAGE
        GENERATE_TEXT_TOOL_NAME -> category == CapabilityCategory.ENTERTAINMENT
        CALCULATE_ENTERTAINMENT_TOOL_NAME -> category == CapabilityCategory.ENTERTAINMENT
        LIST_RENDERERS_TOOL_NAME, RENDER_CONTENT_TOOL_NAME -> category == CapabilityCategory.IMAGE ||
            category == CapabilityCategory.TEXT || category == CapabilityCategory.ENTERTAINMENT && traceryEnabled
        else -> category == CapabilityCategory.OTHER
    } }.distinct().sorted()

/** Category queries share the same request snapshot, but return only their own
 * feature groups and tool names. The legacy aggregate is not declared to models. */
internal fun createCategorizedCapabilitiesTools(
    snapshot: (CapabilityCategory) -> Tool,
    assistant: Assistant,
    linguistic: LinguisticRenderingSettings,
    meiEnabled: Boolean,
    registeredTools: Map<String, Tool>,
    entertainmentEnabled: Boolean = true,
): List<Tool> = CapabilityCategory.entries.map { category ->
    val querySnapshot = snapshot(category)
    val queryDescription = when (category) {
        CapabilityCategory.IMAGE -> "Query current image generation, inspection and visual renderers, including charts, maps and scores. Optional renderer selects format details. Does not generate images or change settings."
        CapabilityCategory.TEXT -> "Query current text and linguistic renderers: Markdown/GFM, formulas, Ruby, IPA, glosses, syntax trees, code and terminal text. Optional renderer selects format details. Display support is not text analysis or speech synthesis."
        CapabilityCategory.ENTERTAINMENT -> "Query current offline text libraries, astrology, Bazi and seeded daily zodiac cards. JSON contracts list each tool, libraries, parameters and other rules. Optional library selects langgen, tracery or lexicon; optional renderer selects an entertainment renderer. Disabled tools cannot be invoked."
        CapabilityCategory.OTHER -> "Query current search, speech, memory, knowledge retrieval, interactive questions, chat suggestions, workspace and other tool names. Optional detail flags expand question or suggestion schemas. Does not execute those tools or change settings."
    }
    Tool(
        name = category.queryTool,
        description = queryDescription,
        parameters = { InputSchema.Obj(buildJsonObject {
            when (category) {
                CapabilityCategory.IMAGE, CapabilityCategory.TEXT -> put("renderer", buildJsonObject {
                    put("type", "string"); put("description", "Optional renderer id/alias in this category, for format limits and an example.")
                })
                CapabilityCategory.ENTERTAINMENT -> {
                    put("renderer",buildJsonObject { put("type","string");put("description","Optional entertainment renderer id for its JSON input schema and example.") })
                    put("library", buildJsonObject {
                    put("type", "string"); put("enum", JsonArray(CREATIVE_TEXT_LIBRARY_IDS.map(::JsonPrimitive)))
                    put("description", "Optional library to inspect; disabled libraries return no invocation parameters.")
                    })
                }
                CapabilityCategory.OTHER -> {
                    put("include_ask_user_details", buildJsonObject { put("type", "boolean"); put("description", "Include question field rules and examples; default false.") })
                    put("include_suggestion_details", buildJsonObject { put("type", "boolean"); put("description", "Include suggestion fields and local draft form examples; default false.") })
                }
            }
        }) },
        systemPrompt = { _, messages ->
            if (messages.any { message -> message.getTools().any { it.isExecuted && it.toolName in RESERVED_CAPABILITY_TOOL_NAMES } }) {
                buildJsonObject {
                    put("tool", category.queryTool)
                    put("snapshot_scope", "current_request")
                    put("instruction", "Use refreshed query results and current tool declarations. Earlier enabled/disabled statements may be outdated. A query does not enable tools or grant approval.")
                }.toString()
            } else ""
        },
        execute = { input ->
            val fields = input as? JsonObject ?: error("Expected a JSON object")
            val allowed = when (category) {
                CapabilityCategory.IMAGE, CapabilityCategory.TEXT -> setOf("renderer")
                CapabilityCategory.ENTERTAINMENT -> setOf("library","renderer")
                CapabilityCategory.OTHER -> setOf("include_ask_user_details", "include_suggestion_details")
            }
            require(fields.keys.all { it in allowed }) { "Unknown parameter for ${category.id} discovery" }
            if (category == CapabilityCategory.OTHER) fields.values.forEach {
                require(it is JsonPrimitive && !it.isString && it.booleanOrNull != null) { "Detail flags must be boolean" }
            }
            val source = Json.parseToJsonElement((querySnapshot.execute(
                if (category == CapabilityCategory.OTHER) input else buildJsonObject {}
            ).single() as UIMessagePart.Text).text).jsonObject
            val names = source.getValue("availableTools").jsonArray.map { it.jsonPrimitive.content }
            val available = source.getValue("toolCallsAvailable").jsonPrimitive.boolean
            val renderingAvailable = (source["rendering"] as? JsonObject)?.get("enabled")?.jsonPrimitive?.booleanOrNull == true
            val libraries = if (available && GENERATE_TEXT_TOOL_NAME in names) assistant.creativeTextTools.enabledLibraries() else emptySet()
            val selectedRenderer = fields["renderer"]?.let {
                require(it is JsonPrimitive && it.isString) { "renderer must be text" }
                RendererCatalog.find(it.content)?.takeIf { renderer -> rendererCategory(renderer) == category }
                    ?: error("Renderer does not belong to this category")
            }
            val selectedLibrary = fields["library"]?.let {
                require(it is JsonPrimitive && it.isString && it.content in CREATIVE_TEXT_LIBRARY_IDS) { "Unknown library" }
                it.content
            }
            require(selectedLibrary==null || selectedRenderer==null) { "Choose library or renderer, not both" }
            val payload = buildJsonObject {
                put("snapshot_scope", "current_request")
                put("category", category.id)
                put("query_tool", category.queryTool)
                put("toolCallsAvailable", available)
                when (category) {
                    CapabilityCategory.IMAGE -> put("image_generation", source.getValue("image_generation"))
                    CapabilityCategory.ENTERTAINMENT -> put("creative_text", buildJsonObject {
                        put("enabled", if (selectedLibrary == null) libraries.isNotEmpty() else selectedLibrary in libraries)
                        put("libraries", buildJsonObject {
                            CREATIVE_TEXT_LIBRARY_IDS.filter { selectedLibrary == null || selectedLibrary == it }.forEach {
                                put(it, buildJsonObject {
                                    put("description", creativeTextLibraryDescription(it))
                                    put("enabled", it in libraries)
                                })
                            }
                        })
                        val inspected = libraries.filter { selectedLibrary == null || selectedLibrary == it }.toSet()
                        if (inspected.isNotEmpty()) put("contract", creativeTextToolManifest(inspected))
                        if (selectedLibrary != null && selectedLibrary !in libraries) put("status", "disabled_by_user_or_unavailable")
                    })
                    CapabilityCategory.OTHER -> listOf("search", "speech", "chat_suggestions", "ask_user", "memory", "knowledgeBase", "features").forEach { key ->
                        source[key]?.let { put(key, it) }
                    }
                    CapabilityCategory.TEXT -> Unit
                }
                if(category==CapabilityCategory.ENTERTAINMENT && selectedLibrary==null) put("calculators", me.rerere.rikkahub.data.render.entertainmentManifest(
                    if(available && CALCULATE_ENTERTAINMENT_TOOL_NAME in names) assistant.entertainmentTools.enabledKinds() else emptySet()))
                if (category != CapabilityCategory.OTHER) put("rendering", buildJsonObject {
                    val renderers = selectedRenderer?.let(::listOf) ?: RendererCatalog.entries.filter { rendererCategory(it) == category && (selectedLibrary==null || it.id==selectedLibrary) }
                    fun enabled(renderer: RendererSpec) = linguistic.enabled(renderer.id) && (renderer.id != "mei" || meiEnabled) &&
                        (renderer.id != "tracery" || assistant.creativeTextTools.tracery) &&
                        (renderer.id !in me.rerere.rikkahub.data.render.entertainmentRendererIds || entertainmentEnabled)
                    val anyEnabled = renderingAvailable && renderers.any(::enabled)
                    put("enabled", anyEnabled)
                    if (renderingAvailable) {
                        put("catalog_version", RendererCatalog.version)
                        if (category == CapabilityCategory.TEXT) put("local_fonts", me.rerere.rikkahub.data.render.LocalFontStyles.capabilities())
                        if (anyEnabled) {
                            put("format_query_tool", LIST_RENDERERS_TOOL_NAME)
                            put("render_tool", RENDER_CONTENT_TOOL_NAME)
                        }
                        put("renderers", buildJsonArray {
                            renderers.forEach { renderer ->
                                val enabled = enabled(renderer)
                                add(buildJsonObject {
                                    put("id", renderer.id); put("enabled", enabled); put("format", renderer.format)
                                    put("description", "Display ${renderer.title} using ${renderer.format}.")
                                    if (!enabled) put("status", "disabled_by_user")
                                    if (selectedRenderer != null && enabled) {
                                        if(renderer.id in me.rerere.rikkahub.data.render.entertainmentRendererIds) put("input_schema",me.rerere.rikkahub.data.render.entertainmentInputSchema(renderer.id))
                                        put("aliases", JsonArray(renderer.aliases.map(::JsonPrimitive)))
                                        put("max_source_chars", renderer.maxChars)
                                        put("example", renderer.example); put("notes", renderer.notes)
                                    }
                                })
                            }
                        })
                    }
                })
                val listed = categorizedToolNames(names, category, assistant.creativeTextTools.tracery || entertainmentEnabled)
                put("availableTools", JsonArray(listed.map(::JsonPrimitive)))
                put("tools", buildJsonArray {
                    listed.forEach { name -> add(buildJsonObject {
                        put("name", name)
                        put("description", if (name == category.queryTool) queryDescription else registeredTools[name]?.description?.takeIf { it.isNotBlank() } ?: missingToolDescription(name))
                    }) }
                })
            }
            listOf(UIMessagePart.Text(payload.toString()))
        },
    )
}
