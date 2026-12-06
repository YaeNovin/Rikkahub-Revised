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
internal val CURRENT_CAPABILITY_TOOL_NAMES = CAPABILITY_QUERY_TOOL_NAMES + setOf(LIST_RENDERERS_TOOL_NAME, WORKSPACE_CONTEXT_TOOL_NAME, SKILL_TOOL_NAME, IMAGE_PARAMETERS_TOOL_NAME, FONT_PARAMETERS_TOOL_NAME)
internal val RESERVED_CAPABILITY_TOOL_NAMES = CAPABILITY_QUERY_TOOL_NAMES + SESSION_CAPABILITIES_TOOL_NAME

internal fun missingToolDescription(): String =
    "Declared without a purpose description; inspect its schema before use. Do not infer capabilities or side effects."

private fun rendererCategory(renderer: RendererSpec): CapabilityCategory = when (renderer.id) {
    "tracery", in me.rerere.rikkahub.data.render.entertainmentRendererIds -> CapabilityCategory.ENTERTAINMENT
    in linguisticRendererIds + setOf("annotated_text", "inline_font", "markdown", "latex", "code", "diff", "terminal") -> CapabilityCategory.TEXT
    else -> CapabilityCategory.IMAGE
}

internal fun categorizedToolNames(names: List<String>, category: CapabilityCategory, traceryEnabled: Boolean): List<String> =
    names.filter { name -> when (name) {
        in CAPABILITY_QUERY_TOOL_NAMES -> name == category.queryTool
        CHAT_IMAGE_TOOL_NAME, INSPECT_GENERATED_IMAGE_TOOL_NAME, IMAGE_PARAMETERS_TOOL_NAME, IMAGE_STATUS_TOOL_NAME -> category == CapabilityCategory.IMAGE
        FONT_PARAMETERS_TOOL_NAME -> category == CapabilityCategory.TEXT
        GENERATE_TEXT_TOOL_NAME -> category == CapabilityCategory.ENTERTAINMENT
        CALCULATE_ENTERTAINMENT_TOOL_NAME -> category == CapabilityCategory.ENTERTAINMENT
        LIST_RENDERERS_TOOL_NAME, RENDER_CONTENT_TOOL_NAME -> category == CapabilityCategory.IMAGE ||
            category == CapabilityCategory.TEXT || category == CapabilityCategory.ENTERTAINMENT && traceryEnabled
        else -> category == CapabilityCategory.OTHER
    } }.distinct().sorted()

/** Small indexes by default. Every large contract needs an explicit section,
 * group or field selector; one discovery call cannot expand other categories. */
internal fun createCategorizedCapabilitiesTools(
    snapshot: (CapabilityCategory, String?) -> Tool,
    assistant: Assistant,
    linguistic: LinguisticRenderingSettings,
    meiEnabled: Boolean,
    registeredTools: Map<String, Tool>,
    entertainmentEnabled: Boolean = true,
    usageFor: (Tool) -> String = { "" },
): List<Tool> = CapabilityCategory.entries.map { category ->
    val description = "Discover ${category.id} capabilities. Default: small section index. Select section for a paged directory, tool for a parameter-name index, parameter for one field, or section=parameters/usage for explicit tool details. " +
        when (category) {
            CapabilityCategory.IMAGE -> "Use get_image_generation_parameters for current image-model options."
            CapabilityCategory.TEXT -> "Use get_font_parameters for one font's rules."
            CapabilityCategory.ENTERTAINMENT -> "Select library then section=parameters/rules/presentation; renderer selects one format."
            CapabilityCategory.OTHER -> "Select feature for one feature's state; details=true expands only that feature."
        }
    lateinit var query: Tool
    query = Tool(
        name = category.queryTool,
        description = description,
        parameters = { InputSchema.Obj(buildJsonObject {
            fun string(key: String, text: String) = put(key, buildJsonObject { put("type", "string"); put("description", text) })
            string("section", "Optional section from the index; defaults to overview.")
            string("tool", "Optional currently declared tool in this category; cannot combine with other selectors.")
            string("parameter", "Optional field name for selected tool/library; returns only that field.")
            put("offset", buildJsonObject { put("type", "integer"); put("minimum", 0); put("description", "Directory offset; default 0.") })
            put("limit", buildJsonObject { put("type", "integer"); put("minimum", 1); put("maximum", 12); put("description", "Directory page size; default 6, maximum 12.") })
            if (category != CapabilityCategory.OTHER) string("renderer", "Optional renderer ID/alias for one format; use alone.")
            if (category == CapabilityCategory.ENTERTAINMENT) string("library", "Optional enabled library: langgen, tracery or lexicon.")
            if (category == CapabilityCategory.OTHER) {
                string("feature", "One feature from the index, e.g. search, memory, knowledgeBase, ask_user or chat_suggestions.")
                put("details", buildJsonObject { put("type", "boolean"); put("description", "Expand only the selected feature; default false.") })
            }
        }) },
        execute = { input ->
            val common = setOf("section", "tool", "parameter", "offset", "limit")
            val extra = when (category) {
                CapabilityCategory.OTHER -> setOf("feature", "details")
                CapabilityCategory.ENTERTAINMENT -> setOf("renderer", "library")
                else -> setOf("renderer")
            }
            val args = toolArguments(input, common + extra)
            fun text(key: String): String? = args[key]?.let {
                require(it is JsonPrimitive && it.isString && it.content.isNotBlank()) { "$key must be nonempty text" }; it.content
            }
            fun integer(key: String, default: Int): Int = args[key]?.let {
                require(it is JsonPrimitive && !it.isString && it.intOrNull != null) { "$key must be integer" }; it.int
            } ?: default
            val section = text("section") ?: "overview"
            val selectedTool = text("tool"); val rendererName = text("renderer"); val library = text("library")
            val feature = text("feature"); val parameter = text("parameter")
            require(listOfNotNull(selectedTool, rendererName, library, feature).size <= 1) { "Select only one tool, renderer, library or feature" }
            val offset = integer("offset", 0); val limit = integer("limit", 6)
            require(offset >= 0 && limit in 1..12) { "Invalid page bounds" }
            val paged = "offset" in args || "limit" in args
            require(!paged || selectedTool == null && rendererName == null && library == null && feature == null && section in setOf("tools", "renderers", "libraries", "calculators")) { "Pagination applies only to directories" }
            require(parameter == null || selectedTool != null || library != null) { "parameter requires tool or library" }
            val details = args["details"]?.let {
                require(it is JsonPrimitive && !it.isString && it.booleanOrNull != null) { "details must be boolean" }; it.boolean
            } ?: false
            require("details" !in args || feature != null) { "details requires feature" }
            fun payload(block: JsonObjectBuilder.() -> Unit): List<UIMessagePart> = listOf(UIMessagePart.Text(buildJsonObject {
                put("snapshot_scope", "current_request"); put("category", category.id); block()
            }.toString()))
            fun JsonObjectBuilder.page(key: String, values: List<JsonElement>) {
                put(key, JsonArray(values.drop(offset).take(limit))); put("total", values.size)
                if (offset.toLong() + limit < values.size) put("next_offset", offset + limit)
            }
            val listed = categorizedToolNames(registeredTools.keys.toList() + query.name, category, assistant.creativeTextTools.tracery || entertainmentEnabled)
            if (selectedTool != null) {
                require(section in setOf("overview", "parameters", "usage") && (parameter == null || section != "usage")) { "Invalid tool section" }
                val target = if (selectedTool == query.name) query else registeredTools[selectedTool]?.takeIf { it.name in listed }
                return@Tool payload {
                    put("tool", selectedTool); put("available", target != null)
                    if (target == null) put("status", "not_declared_in_category") else {
                        val schema = target.parameters() as? InputSchema.Obj
                        when {
                            parameter != null -> {
                                require(schema != null && parameter in schema.properties) { "Unknown tool parameter" }
                                put("parameter", parameter); put("schema", schema.properties.getValue(parameter))
                                put("required", parameter in schema.required.orEmpty())
                            }
                            section == "parameters" -> put("parameters", buildJsonObject {
                                put("type", "object"); put("properties", schema?.properties ?: buildJsonObject {})
                                schema?.required?.let { put("required", JsonArray(it.map(::JsonPrimitive))) }
                            })
                            section == "usage" -> {
                                val usage = usageFor(target)
                                put("usage", if (usage.isBlank()) JsonPrimitive(target.description) else runCatching { Json.parseToJsonElement(usage) }.getOrElse { JsonPrimitive(usage) })
                            }
                            else -> {
                                put("description", target.description)
                                put("required", JsonArray(schema?.required.orEmpty().map(::JsonPrimitive)))
                                put("optional", JsonArray(schema?.properties.orEmpty().keys.filterNot { it in schema?.required.orEmpty() }.map(::JsonPrimitive)))
                                put("sections", JsonArray(listOf("parameters", "usage").map(::JsonPrimitive)))
                            }
                        }
                    }
                }
            }
            val renderingAvailable = LIST_RENDERERS_TOOL_NAME in registeredTools && RENDER_CONTENT_TOOL_NAME in registeredTools
            fun enabled(renderer: RendererSpec) = rendererEnabled(renderer, linguistic, meiEnabled, assistant.creativeTextTools.tracery, entertainmentEnabled)
            val renderers = RendererCatalog.entries.filter { rendererCategory(it) == category }
            if (rendererName != null) {
                require(section == "overview") { "renderer supplies its own format details" }
                val renderer = RendererCatalog.find(rendererName)?.takeIf { rendererCategory(it) == category } ?: error("Renderer does not belong to this category")
                return@Tool payload {
                    put("rendering", buildJsonObject {
                        put("enabled", renderingAvailable && enabled(renderer))
                        if (renderingAvailable) {
                            put("catalog_version", RendererCatalog.version); put("render_tool", RENDER_CONTENT_TOOL_NAME)
                            put("renderers", JsonArray(listOf(rendererCapability(renderer, enabled(renderer), true))))
                            if (renderer.id == "inline_font" && enabled(renderer)) put("local_fonts", fontParameterIndex())
                        }
                    })
                }
            }
            if (library != null) {
                require(category == CapabilityCategory.ENTERTAINMENT && library in CREATIVE_TEXT_LIBRARY_IDS) { "Unknown library" }
                require(section in setOf("overview", "parameters", "rules", "presentation") && (parameter == null || section in setOf("overview", "parameters"))) { "Invalid library section" }
                val available = GENERATE_TEXT_TOOL_NAME in registeredTools && library in assistant.creativeTextTools.enabledLibraries()
                return@Tool payload {
                    put("creative_text", buildJsonObject {
                        put("library", library); put("enabled", available)
                        if (!available) put("status", "disabled_by_user_or_unavailable") else {
                            val schema = creativeTextParameters(setOf(library))
                            when {
                                parameter != null -> {
                                    require(parameter in schema.properties) { "Unknown library parameter" }
                                    put("parameter", parameter); put("schema", schema.properties.getValue(parameter))
                                    put("required", parameter in schema.required.orEmpty())
                                }
                                section == "parameters" -> put("parameters", buildJsonObject {
                                    put("type", "object"); put("properties", schema.properties)
                                    put("required", JsonArray(schema.required.orEmpty().map(::JsonPrimitive))); put("additionalProperties", false)
                                })
                                section == "rules" || section == "presentation" -> {
                                    val other = creativeTextToolManifest(setOf(library), includeParameters = false).getValue("other").jsonObject
                                    if (section == "presentation") put("presentation", other.getValue("presentation"))
                                    else put("rules", JsonObject(other - "presentation"))
                                }
                                else -> {
                                    put("description", creativeTextLibraryDescription(library))
                                    put("required", JsonArray(schema.required.orEmpty().map(::JsonPrimitive)))
                                    put("optional", JsonArray(schema.properties.keys.filterNot { it in schema.required.orEmpty() }.map(::JsonPrimitive)))
                                    put("sections", JsonArray(listOf("parameters", "rules", "presentation").map(::JsonPrimitive)))
                                }
                            }
                        }
                    })
                }
            }
            val featureNames = listOf("search", "speech", "memory", "knowledgeBase", "ask_user", "chat_suggestions", "workspace", "skills")
            if (feature != null) {
                require(category == CapabilityCategory.OTHER && feature in featureNames && section == "overview") { "Unknown feature" }
                val source = Json.parseToJsonElement((snapshot(category, feature).execute(buildJsonObject {
                    if (feature == "ask_user" && details) put("include_ask_user_details", true)
                    if (feature == "chat_suggestions" && details) put("include_suggestion_details", true)
                }).single() as UIMessagePart.Text).text).jsonObject
                return@Tool payload {
                    val value = when (feature) {
                        "workspace" -> buildJsonObject { put("bound", assistant.workspaceId != null); put("query_tool", WORKSPACE_CONTEXT_TOOL_NAME) }
                        "skills" -> buildJsonObject { put("enabled", assistant.enabledSkills.isNotEmpty()); put("query_tool", SKILL_TOOL_NAME) }
                        else -> source[feature] ?: buildJsonObject { put("enabled", false) }
                    }
                    put(feature, if (feature == "speech" && !details && value is JsonObject) JsonObject(value.filterKeys { it in setOf("enabled", "tool", "provider", "model") }) else value)
                }
            }
            val sections = when (category) {
                CapabilityCategory.IMAGE -> listOf("image_generation", "renderers", "tools")
                CapabilityCategory.TEXT -> listOf("fonts", "renderers", "tools")
                CapabilityCategory.ENTERTAINMENT -> listOf("libraries", "calculators", "renderers", "tools")
                CapabilityCategory.OTHER -> listOf("tools")
            }
            require(section == "overview" || section in sections) { "Unknown directory section" }
            val imageState = if (section == "image_generation") Json.parseToJsonElement(
                (snapshot(category, "image_generation").execute(buildJsonObject {}).single() as UIMessagePart.Text).text
            ).jsonObject.getValue("image_generation") else null
            payload {
                when (section) {
                    "tools" -> page("tools", listed.map { name -> buildJsonObject {
                        put("name", name); put("description", if (name == query.name) description else registeredTools.getValue(name).description)
                    } })
                    "renderers" -> {
                        put("rendering", buildJsonObject {
                            put("enabled", renderingAvailable)
                            if (renderingAvailable) { put("catalog_version", RendererCatalog.version); page("renderers", renderers.map { rendererCapability(it, enabled(it), false) }) }
                        })
                    }
                    "fonts" -> put("fonts", if (renderingAvailable) fontParameterIndex() else buildJsonObject { put("enabled", false) })
                    "libraries" -> page("libraries", CREATIVE_TEXT_LIBRARY_IDS.map { id -> buildJsonObject {
                        put("id", id); put("enabled", GENERATE_TEXT_TOOL_NAME in registeredTools && id in assistant.creativeTextTools.enabledLibraries()); put("description", creativeTextLibraryDescription(id))
                    } })
                    "calculators" -> {
                        val kinds = if (CALCULATE_ENTERTAINMENT_TOOL_NAME in registeredTools) assistant.entertainmentTools.enabledKinds() else emptySet()
                        page("calculators", me.rerere.rikkahub.data.render.entertainmentManifest(kinds, includeParameters = false).getValue("libraries").jsonArray)
                    }
                    "image_generation" -> {
                        put("image_generation", requireNotNull(imageState))
                    }
                    else -> {
                        put("sections", JsonArray(sections.map(::JsonPrimitive))); put("tool_count", listed.size)
                        if (category == CapabilityCategory.OTHER) put("features", JsonArray(featureNames.map(::JsonPrimitive)))
                        if (category == CapabilityCategory.IMAGE && IMAGE_PARAMETERS_TOOL_NAME in registeredTools) put("parameters_query_tool", IMAGE_PARAMETERS_TOOL_NAME)
                    }
                }
            }
        },
    )
    query
}
