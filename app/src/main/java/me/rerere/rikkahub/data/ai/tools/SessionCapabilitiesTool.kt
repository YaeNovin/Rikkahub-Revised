package me.rerere.rikkahub.data.ai.tools

import me.rerere.rikkahub.data.model.memoryCapabilityMode

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import me.rerere.ai.ui.AskUserContract
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Assistant

internal const val SESSION_CAPABILITIES_TOOL_NAME = "get_session_capabilities"

/** Reserve discovery for the app and bind it to exactly the manifest being sent.
 * A stale caller-supplied definition must not shadow this request's snapshot. */
internal fun List<Tool>.withSessionCapabilitiesTool(
    assistant: Assistant,
    knowledgeBaseCapabilities: KnowledgeBaseCapabilities = KnowledgeBaseCapabilities.fromAssistant(assistant),
    suggestionCapabilities: ((details: Boolean) -> JsonObject)? = null,
    searchCapabilities: JsonObject? = null,
    linguisticRendering: me.rerere.rikkahub.data.render.LinguisticRenderingSettings = me.rerere.rikkahub.data.render.LinguisticRenderingSettings(),
    meiRenderingEnabled: Boolean = true,
    entertainmentRenderingEnabled: Boolean = true,
    speechCapabilities: JsonObject? = null,
    model: Model = Model(),
    messages: List<UIMessage> = emptyList(),
): List<Tool> {
    val registered = filterNot { it.name in RESERVED_CAPABILITY_TOOL_NAMES }.map { tool ->
        if (tool.description.isNotBlank()) tool else tool.copy(description = missingToolDescription())
    }
    val names = registered.map(Tool::name) + CAPABILITY_QUERY_TOOL_NAMES
    val snapshot: (CapabilityCategory, String?) -> Tool = { category, feature -> createSessionCapabilitiesTool(
        assistant = assistant,
        linguisticRendering = linguisticRendering,
        meiRenderingEnabled = meiRenderingEnabled,
        entertainmentRenderingEnabled = entertainmentRenderingEnabled,
        toolCallsAvailable = true,
        availableToolNames = { names },
        knowledgeBaseCapabilities = knowledgeBaseCapabilities,
        suggestionCapabilities = suggestionCapabilities,
        searchCapabilities = searchCapabilities,
        speechCapabilities = speechCapabilities,
        category = category,
        featureFilter = feature,
    ) }
    return registered + createCategorizedCapabilitiesTools(snapshot, assistant, linguisticRendering, meiRenderingEnabled, registered.associateBy(Tool::name), entertainmentRenderingEnabled, usageFor = { it.systemPrompt(model, messages) })
}

data class KnowledgeBaseCapabilities(
    val boundCount: Int,
    val enabledCount: Int,
    val ragEnabledCount: Int,
) {
    companion object {
        fun fromAssistant(assistant: Assistant) = KnowledgeBaseCapabilities(
            boundCount = assistant.knowledgeBaseIds.size,
            enabledCount = assistant.knowledgeBaseIds.size,
            ragEnabledCount = assistant.knowledgeBaseIds.size,
        )
    }
}

/**
 * Reports non-sensitive feature flags for the active assistant session. This
 * lets a model make decisions from actual configuration instead of guessing.
 */
internal fun createSessionCapabilitiesTool(
    assistant: Assistant,
    toolCallsAvailable: Boolean,
    availableToolNames: () -> List<String>,
    knowledgeBaseCapabilities: KnowledgeBaseCapabilities = KnowledgeBaseCapabilities.fromAssistant(assistant),
    suggestionCapabilities: ((details: Boolean) -> JsonObject)? = null,
    searchCapabilities: JsonObject? = null,
    linguisticRendering: me.rerere.rikkahub.data.render.LinguisticRenderingSettings = me.rerere.rikkahub.data.render.LinguisticRenderingSettings(),
    meiRenderingEnabled: Boolean = true,
    entertainmentRenderingEnabled: Boolean = true,
    speechCapabilities: JsonObject? = null,
    category: CapabilityCategory? = null,
    featureFilter: String? = null,
): Tool = Tool(
    name = SESSION_CAPABILITIES_TOOL_NAME,
    description = "Inspect the active assistant session's non-sensitive feature flags, retrieval modes, chat suggestion configuration and available tool names. Use include_suggestion_details=true for suggestion fields, draft actions and local form rules. This query cannot create suggestion cards or change settings.",
    parameters = { InputSchema.Obj(properties = buildJsonObject {
        put("include_ask_user_details", buildJsonObject { put("type", "boolean"); put("description", "Include ask_user field rules and examples; default false.") })
        put("include_suggestion_details", buildJsonObject { put("type", "boolean"); put("description", "Include chat suggestion output fields, limits and local draft-form examples; default false.") })
    }) },
    execute = { input ->
        val names = if (toolCallsAvailable) availableToolNames().distinct().sorted() else emptyList()
        val details = ((input as? JsonObject)?.get("include_ask_user_details") as? JsonPrimitive)?.booleanOrNull == true
        val knowledgeEnabled = knowledgeBaseCapabilities.enabledCount > 0
        val knowledgeRetrievalMode = when {
            knowledgeBaseCapabilities.boundCount == 0 -> "disabled"
            !knowledgeEnabled -> "disabled_by_user"
            knowledgeBaseCapabilities.ragEnabledCount > 0 -> "background_silent_with_forced_sources"
            else -> "tool_only"
        }
        val memoryMode = assistant.memoryCapabilityMode()
        listOf(
            UIMessagePart.Text(
                buildJsonObject {
                    put("snapshot_scope", "current_request")
                    put("toolCallsAvailable", toolCallsAvailable)
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "search")) searchCapabilities?.let { put("search", it) }
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "speech")) put("speech", buildJsonObject {
                        val enabled = toolCallsAvailable && "text_to_speech" in names &&
                            (speechCapabilities?.get("enabled") as? JsonPrimitive)?.booleanOrNull == true
                        if (enabled) speechCapabilities.forEach { (key, value) -> put(key, value) }
                        put("enabled", enabled)
                    })
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "chat_suggestions")) suggestionCapabilities?.let { capabilities ->
                        val includeDetails = ((input as? JsonObject)?.get("include_suggestion_details") as? JsonPrimitive)?.booleanOrNull == true
                        put("chat_suggestions", capabilities(includeDetails))
                    }
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "ask_user")) put("ask_user", buildJsonObject {
                        val enabled = toolCallsAvailable && "ask_user" in names
                        put("enabled", enabled)
                        if (enabled) AskUserContract.capabilities(details).forEach { (key, value) -> put(key, value) }
                    })
                    if (category == null || category == CapabilityCategory.IMAGE) put("image_generation", buildJsonObject {
                        val enabled = CHAT_IMAGE_TOOL_NAME in names
                        put("enabled", enabled)
                        if (!enabled) {
                            put("status", "disabled")
                        } else {
                            put("tool", CHAT_IMAGE_TOOL_NAME)
                            put("requires_user_confirmation", !assistant.autoApproveImageGeneration)
                            put("autonomous_invocation", assistant.autoApproveImageGeneration)
                            put("inspection", if (INSPECT_GENERATED_IMAGE_TOOL_NAME in names) "on_demand" else "unavailable")
                            put("ask_user_changes_parameters", false)
                            put("max_requests_per_user_turn", 1)
                            put("model_can_override_parameters", true)
                            put("parameters_query_tool", IMAGE_PARAMETERS_TOOL_NAME)
                            put("status_tool", IMAGE_STATUS_TOOL_NAME)
                            put("execution_mode", "background_by_default")
                        }
                    })
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "memory")) put("memory", buildJsonObject {
                        put("enabled", assistant.enableMemory || assistant.enableMemoryRag)
                        put("mode", memoryMode)
                        put("episodicEnabled", assistant.enableMemory && assistant.enableEpisodicMemory)
                        put("usesGlobalMemory", assistant.enableMemory && assistant.useGlobalMemory)
                    })
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "knowledgeBase")) put("knowledgeBase", buildJsonObject {
                        put("enabled", knowledgeEnabled)
                        put("boundCount", knowledgeBaseCapabilities.boundCount)
                        put("enabledCount", knowledgeBaseCapabilities.enabledCount)
                        put("ragEnabledCount", knowledgeBaseCapabilities.ragEnabledCount)
                        put("retrievalMode", knowledgeRetrievalMode)
                        put("sourceCardsEnabled", knowledgeEnabled)
                        put("sourceTextAppended", false)
                    })
                    if ((category == null || category == CapabilityCategory.OTHER) && (featureFilter == null || featureFilter == "features")) put("features", buildJsonObject {
                        put("recentChatsReference", assistant.enableRecentChatsReference)
                        put("webSearch", "search_web" in names ||
                            (searchCapabilities?.get("external") as? JsonPrimitive)?.booleanOrNull == true ||
                            (searchCapabilities?.get("native") as? JsonPrimitive)?.booleanOrNull == true)
                        put("workspaceBound", assistant.workspaceId != null)
                        put("skillsEnabled", assistant.enabledSkills.isNotEmpty())
                    })
                    if (category != CapabilityCategory.OTHER) put("rendering", buildJsonObject {
                        val enabled = LIST_RENDERERS_TOOL_NAME in names && RENDER_CONTENT_TOOL_NAME in names
                        put("enabled", enabled)
                        if (enabled) {
                            put("list_tool", LIST_RENDERERS_TOOL_NAME)
                            put("render_tool", RENDER_CONTENT_TOOL_NAME)
                            put("catalog_version", me.rerere.rikkahub.data.render.RendererCatalog.version)
                            put("linguistic_renderers", buildJsonObject {
                                (me.rerere.rikkahub.data.render.linguisticRendererIds + "annotated_text").forEach { put(it, linguisticRendering.enabled(it)) }
                            })
                            put("music_renderers", buildJsonObject {
                                put("abc", true); put("jianpu", true); put("musicxml", true); put("mei", meiRenderingEnabled)
                            })
                            put("entertainment_renderers",entertainmentRenderingEnabled)
                            put("html_auto_render", false)
                            put("author_scripts_allowed", false)
                        }
                    })
                    if (category == null) put("creative_text", buildJsonObject {
                        val libraries = assistant.creativeTextTools.enabledLibraries()
                        val enabled = toolCallsAvailable && GENERATE_TEXT_TOOL_NAME in names && libraries.isNotEmpty()
                        put("enabled", enabled)
                        if (enabled) {
                            put("tool", GENERATE_TEXT_TOOL_NAME)
                            put("offline", true)
                            put("contract", creativeTextToolManifest(libraries, includeParameters = false))
                            put("candidate_format", "details[data-rikka-candidates=1][data-purpose] + [label](#rk-candidate)")
                            put("candidate_action", "tap_sends_user_message")
                        }
                    })
                    put("availableTools", buildJsonArray {
                        names.forEach(::add)
                    })
                }.toString()
            )
        )
    },
)
