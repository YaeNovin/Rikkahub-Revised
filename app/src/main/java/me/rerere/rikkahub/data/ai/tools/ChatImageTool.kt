package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ImageGenerationConstraints
import me.rerere.rikkahub.data.model.ImageGenerationRequestState
import me.rerere.rikkahub.utils.JsonInstant
import java.security.MessageDigest
import java.util.UUID

const val CHAT_IMAGE_TOOL_NAME = "generate_image"
const val INSPECT_GENERATED_IMAGE_TOOL_NAME = "inspect_generated_image"
const val CHAT_IMAGE_TOOL_TASK_KEY = "image_generation_task_id"
private const val IMAGE_PREPARATION_ERROR_KEY = "image_generation_preparation_error"
const val CHAT_IMAGE_TOOL_APPROVAL_TTL = 60 * 60 * 1000L

internal fun imageToolPendingMetadata(original: JsonObject?, taskId: String) =
    JsonObject(original.orEmpty() + (CHAT_IMAGE_TOOL_TASK_KEY to JsonPrimitive(taskId)))

/** Parameter validation is not a user denial. Return it through the regular
 * execution-result path so the model can correct an unsubmitted proposal. */
internal fun imageToolPreparationFailure(tool: me.rerere.ai.ui.UIMessagePart.Tool, error: Exception) = tool.copy(
    metadata = JsonObject(tool.metadata.orEmpty() + (IMAGE_PREPARATION_ERROR_KEY to buildJsonObject {
        put("status", "invalid_request"); put("submitted", false)
        put("error", (error.message ?: "无法创建图片任务").take(500))
        put("help", "Query get_image_generation_parameters for the current configuration and supported fields. Existing tasks must not be resubmitted.")
    })),
)

internal fun imageToolPreparationResult(tool: me.rerere.ai.ui.UIMessagePart.Tool): List<me.rerere.ai.ui.UIMessagePart>? =
    (tool.metadata?.get(IMAGE_PREPARATION_ERROR_KEY) as? JsonObject)?.let { listOf(me.rerere.ai.ui.UIMessagePart.Text(it.toString())) }

@Serializable
data class ChatImageToolRequest(
    val modelId: String,
    val providerId: String,
    val modelName: String,
    val providerName: String,
    val routeHash: String,
    val options: ImageGenerationRequestState,
    val automatic: Boolean = false,
    val waitForCompletion: Boolean = false,
    val allowBackgroundCompletion: Boolean = false,
)

fun imageToolTaskId(conversationId: String, messageId: String, callId: String): String =
    UUID.nameUUIDFromBytes("$conversationId\u0000$messageId\u0000$callId".toByteArray(Charsets.UTF_8)).toString()

fun imageToolHash(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal fun validImageToolSize(value: String, constraints: ImageGenerationConstraints): Boolean {
    if (!constraints.supportsSize || value == "auto" || value in constraints.supportedSizes.orEmpty()) return true
    if (!constraints.supportsCustomSize) return false
    val match = Regex("^(\\d+)[xX×](\\d+)$").matchEntire(value.trim()) ?: return false
    val width = match.groupValues[1].toIntOrNull() ?: return false
    val height = match.groupValues[2].toIntOrNull() ?: return false
    if (width <= 0 || height <= 0) return false
    constraints.customSizeMultiple?.let { if (it <= 0 || width % it != 0 || height % it != 0) return false }
    constraints.customSizeMaxDimension?.let { if (width > it || height > it) return false }
    val pixels = width.toLong() * height
    constraints.customSizeMinPixels?.let { if (pixels < it) return false }
    constraints.customSizeMaxPixels?.let { if (pixels > it) return false }
    constraints.customSizeMaxAspectRatio?.let { if (maxOf(width, height).toLong() > minOf(width, height).toLong() * it) return false }
    return true
}

fun ImageGenerationConstraints.forChatImageTool() = copy(maxOutputImages = maxOutputImages.coerceAtLeast(1))

internal fun chatImageToolDefinition(automatic: Boolean = false, inspectionAvailable: Boolean = false, contract: ChatImageParameters? = null) = Tool(
    name = CHAT_IMAGE_TOOL_NAME,
    description = (if (automatic) "Generate images with the configured image model; autonomous invocation is enabled. "
        else "Generate images with the configured image model; user confirmation is required. ") +
        "Write the visual prompt yourself. Query get_image_generation_parameters for supported options and configuration_id before overriding defaults. Omitted options retain user defaults. Generation runs independently: continue answering other parts, but do not finish this response while images are queued or running. Use get_image_generation_status to check progress; wait_for_completion=true waits without repeated polling. The app also waits before allowing the response to finish. Set allow_background_completion=true ONLY if the user explicitly asked in advance to finish the reply without waiting for images. Never infer that permission or cancel images yourself. One request per user turn; never retry failed/uncertain paid work. Clarification with ask_user must finish first. Exclude unrelated private history and system prompts. " +
        (if (inspectionAvailable) "Optionally call inspect_generated_image with the returned task_id before describing visual details."
        else "The result is text-only for this model; do not claim to see image content."),
    parameters = {
        contract?.schema() ?: InputSchema.Obj(buildJsonObject {
            put("prompt", buildJsonObject {
                put("type", "string"); put("description", "Visual prompt; no model or generation parameters")
                put("minLength", 1); put("maxLength", 12_000)
            })
        }, required = listOf("prompt"))
    },
    needsApproval = { true },
    execute = { error("Image generation requires the app's task-bound confirmation") },
)

/** Only saved, conversation-owned task IDs are accepted, never a model-supplied URL/path. */
fun inspectGeneratedImageTool(execute: suspend (String) -> List<me.rerere.ai.ui.UIMessagePart>) = Tool(
    name = INSPECT_GENERATED_IMAGE_TOOL_NAME,
    description = "Optionally view the saved images from generate_image when visual inspection is useful. Pass its task_id. This does not generate again or change image parameters. Only images in the current conversation branch are accessible.",
    parameters = { InputSchema.Obj(buildJsonObject {
        put("task_id", buildJsonObject { put("type", "string") })
    }, required = listOf("task_id")) },
    execute = { args ->
        require(args.jsonObject.keys == setOf("task_id")) { "Only task_id is accepted" }
        execute(requireNotNull(args.jsonObject["task_id"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull))
    },
)
