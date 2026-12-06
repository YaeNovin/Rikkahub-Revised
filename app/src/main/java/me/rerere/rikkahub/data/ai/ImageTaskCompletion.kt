package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.db.entity.ChatImageToolTaskEntity
import me.rerere.rikkahub.utils.JsonInstant
import kotlin.uuid.Uuid

internal val runningImageTaskStatuses = setOf("queued", "running")

/** Room observation suspends without polling or taking ownership of the image Job. */
internal suspend fun waitForImageTaskCompletion(observe: Flow<ChatImageToolTaskEntity?>, waitMillis: Long?): Boolean {
    suspend fun terminal() { observe.first { it == null || it.status !in runningImageTaskStatuses } }
    if (waitMillis == null) { terminal(); return true }
    require(waitMillis > 0)
    return withTimeoutOrNull(waitMillis) { terminal(); true } ?: false
}

internal fun imageTaskResult(task: ChatImageToolTaskEntity, now: Long = System.currentTimeMillis()): List<UIMessagePart> {
    val images = JsonInstant.decodeFromString<List<String>>(task.imagesJson)
    val request = JsonInstant.decodeFromString<ChatImageToolRequest>(task.requestJson)
    val active = task.status in runningImageTaskStatuses
    return listOf(UIMessagePart.Text(buildJsonObject {
        put("status", task.status)
        put("image_count", images.size)
        put("task_id", task.id)
        put("is_terminal", task.status !in runningImageTaskStatuses && task.status !in setOf("pending", "approved"))
        put("elapsed_seconds", ((now - task.createdAt).coerceAtLeast(0) / 1000))
        put("allow_background_completion", request.allowBackgroundCompletion)
        if (active) put("next_check", "get_image_generation_status(task_id, wait_for_completion=true)")
        put("instruction", when {
            active && request.allowBackgroundCompletion -> "The user allowed this reply to finish before images arrive. Continue answering; the image task remains independent. Check local status only as needed; never resubmit or cancel it."
            active -> "Continue answering other parts, but do not end this response while the image task is queued or running. Call get_image_generation_status with wait_for_completion=true rather than polling repeatedly. The app will also wait before finishing. Never resubmit or cancel the image task."
            images.isNotEmpty() -> "Images were saved and displayed. Continue the response with this final status. Describe visual details only after inspecting actual image input with an available tool. Do not generate again to retry this reply."
            else -> "No completed image is available. Explain this final status. Do not automatically call generate_image again; an uncertain request may already have been billed."
        })
        task.error?.let { put("error", it) }
    }.toString())) + images.map { UIMessagePart.Image(it) }
}

private fun UIMessagePart.Tool.imageStatus(taskId: String): String? {
    if (toolName != CHAT_IMAGE_TOOL_NAME && toolName != IMAGE_STATUS_TOOL_NAME) return null
    return output.filterIsInstance<UIMessagePart.Text>().firstNotNullOfOrNull { text ->
        val value = runCatching { JsonInstant.parseToJsonElement(text.text) as? JsonObject }.getOrNull()
        if (value != null && (value["task_id"] as? JsonPrimitive)?.content == taskId)
            (value["status"] as? JsonPrimitive)?.content else null
    }
}

internal data class ImageCompletionUpdate(val taskId: String, val output: List<UIMessagePart>)

/** A provider finishing its stream is not permission to abandon a running image task.
 * Only the current real user turn and its persisted, bound call may hold completion. */
internal class ImageTurnCompletionGuard(
    private val read: suspend (String) -> ChatImageToolTaskEntity?,
    private val waitForResult: suspend (String, Uuid) -> List<UIMessagePart>,
) {
    suspend fun beforeFinish(
        conversationId: Uuid,
        messages: List<UIMessage>,
        onWaiting: suspend () -> Unit,
    ): ImageCompletionUpdate? {
        val start = messages.indexOfLast { it.role == MessageRole.USER }
        if (start < 0) return null
        val turn = messages.drop(start + 1).filter { it.role == MessageRole.ASSISTANT }
        for (message in turn) for (tool in message.getTools()) {
            if (tool.toolName != CHAT_IMAGE_TOOL_NAME || !tool.isExecuted) continue
            val id = imageToolTaskId(conversationId.toString(), message.id.toString(), tool.toolCallId)
            val task = read(id) ?: continue
            validateImageToolBinding(task, conversationId, message.id, tool)
            if (task.sourceMessageId != messages[start].id.toString() || task.status in setOf("pending", "approved")) continue
            val request = JsonInstant.decodeFromString<ChatImageToolRequest>(task.requestJson)
            if (request.allowBackgroundCompletion) continue
            val observed = turn.flatMap(UIMessage::getTools).mapNotNull { it.imageStatus(id) }.lastOrNull()
            if (task.status !in runningImageTaskStatuses && observed == task.status) continue
            if (task.status in runningImageTaskStatuses) onWaiting()
            // This only observes the existing task. It cannot submit paid work or cancel it.
            return ImageCompletionUpdate(id, waitForResult(id, conversationId))
        }
        return null
    }
}

/** Refresh existing executed results; preserve call IDs, provider metadata and all user text.
 * No fabricated tool calls or synthetic user messages are added to history. */
internal fun List<UIMessage>.withImageCompletion(update: ImageCompletionUpdate): List<UIMessage> {
    val start = indexOfLast { it.role == MessageRole.USER }
    return mapIndexed { index, message ->
        if (index <= start || message.role != MessageRole.ASSISTANT) message
        else message.copy(parts = message.parts.map { part ->
            if (part is UIMessagePart.Tool && part.imageStatus(update.taskId) != null)
                part.copy(output = update.output) else part
        })
    }
}
