package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*

import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ImageGenerationConstraints
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.AskUserProtocol
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.local.buildAskUserTool
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.resolveChatImageModel

/** One registration boundary for the request manifest, capability discovery and HITL support. */
internal fun List<Tool>.withChatImageTools(
    settings: Settings,
    assistant: Assistant,
    chatModel: Model,
    hasConversation: Boolean,
    constraintsFor: (ProviderSetting, Model) -> ImageGenerationConstraints,
    inspect: suspend (String) -> List<UIMessagePart>,
    status: suspend (String, Boolean, Int) -> List<UIMessagePart> = { _, _, _ -> error("Image status requires a conversation") },
    parameterAccess: ImageParameterAccess = ImageParameterAccess(),
): List<Tool> {
    // These names belong to the app's task-bound tools, not a second independent registration.
    val base = filterNot { it.name in setOf(CHAT_IMAGE_TOOL_NAME, INSPECT_GENERATED_IMAGE_TOOL_NAME, IMAGE_PARAMETERS_TOOL_NAME, IMAGE_STATUS_TOOL_NAME) }
    if (!hasConversation || !assistant.enableImageGenerationTool || ModelAbility.TOOL !in chatModel.abilities) return base
    val imageModel = settings.resolveChatImageModel() ?: return base
    if (imageModel.modelId.isBlank()) return base
    if (imageModel.findProvider(settings.providers, checkOverwrite = false)?.enabled != true) return base
    val provider = imageModel.findProvider(settings.providers) ?: return base
    val constraints = constraintsFor(provider, imageModel).forChatImageTool()
    if (!constraints.supportsGeneration) return base
    val contract = ChatImageParameters(imageModel, constraints, imageConfigurationId(provider, imageModel, constraints), parameterAccess)

    val inspectionAvailable = Modality.IMAGE in chatModel.inputModalities
    return buildList {
        addAll(base)
        add(chatImageToolDefinition(assistant.autoApproveImageGeneration, inspectionAvailable, contract))
        add(contract.queryTool())
        add(Tool(
            name = IMAGE_STATUS_TOOL_NAME,
            description = "Read an existing image task's local status, elapsed time and completion flag. Default returns immediately. While queued/running, do not finish the response unless the user explicitly allowed background completion. Use wait_for_completion=true for a bounded wait instead of repeated polling; a timeout means still running, not failed. Does not submit, retry or cancel image generation.",
            parameters = { me.rerere.ai.core.InputSchema.Obj(kotlinx.serialization.json.buildJsonObject {
                put("task_id", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("string")) })
                put("wait_for_completion", kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("boolean")) })
                put("wait_timeout_seconds", buildJsonObject {
                    put("type", "integer"); put("minimum", 1); put("maximum", 60); put("default", 30)
                    put("description", "Only with wait_for_completion=true; maximum wait duration, not a generation timeout.")
                })
            }, listOf("task_id")) },
            execute = { input ->
                val args = toolArguments(input, setOf("task_id", "wait_for_completion", "wait_timeout_seconds"))
                val id = (args["task_id"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: error("task_id must be a nonempty string")
                val wait = args["wait_for_completion"]?.let {
                    require(it is kotlinx.serialization.json.JsonPrimitive && !it.isString && it.booleanOrNull != null) { "wait_for_completion must be boolean" }
                    it.boolean
                } ?: false
                val timeout = args["wait_timeout_seconds"]?.let {
                    require(it is JsonPrimitive && !it.isString && it.intOrNull?.let { seconds -> seconds in 1..60 } == true) { "wait_timeout_seconds must be an integer from 1 to 60" }
                    it.int
                } ?: 30
                require(wait || "wait_timeout_seconds" !in args) { "wait_timeout_seconds requires wait_for_completion=true" }
                status(id, wait, timeout)
            },
        ))
        // Keep an explicitly enabled generic ask_user unchanged, and never inject it when
        // image generation is unavailable. Its schema has no image-generation options.
        if (none { it.name == AskUserProtocol.TOOL_NAME }) add(buildAskUserTool())
        if (inspectionAvailable) add(inspectGeneratedImageTool(inspect))
    }
}
