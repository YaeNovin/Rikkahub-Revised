package me.rerere.ai.provider

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

// Local provenance, never a wire field. Stamp individual parts so a resumed answer can contain
// parts from different providers without relabelling the earlier provider's signatures.
private const val PROVIDER_SCOPE = "rikkahub_provider_scope"
private val PROTOCOL_STATE_KEYS = setOf("signature", "thoughtSignature", "functionCallId", "reasoning_id",
    "encrypted_content", "openrouter_reasoning_details", "google_interaction_step", "google_interaction_step_key",
    "server_tool_protocol", "server_tool_call", "server_tool_call_index", "server_tool_result", "server_tool_result_index")

private fun JsonObject?.scoped(scope: String, force: Boolean = false): JsonObject? =
    if (force || this?.keys?.any { it in PROTOCOL_STATE_KEYS } == true)
        JsonObject(orEmpty() + (PROVIDER_SCOPE to JsonPrimitive(scope))) else this

/** Only tag protocol-owned state; ordinary text and user/tool attachments need no provenance. */
internal fun StreamChunk.withProviderScope(scope: String): StreamChunk = when (this) {
    is StreamChunk.TextDelta -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ReasoningStart -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ReasoningDelta -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ReasoningEnd -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ToolCallStart -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ToolCallDelta -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ServerToolStart -> copy(metadata = metadata.scoped(scope, force = true))
    is StreamChunk.ServerToolInputDelta -> copy(metadata = metadata.scoped(scope, force = true))
    is StreamChunk.ServerToolEnd -> copy(metadata = metadata.scoped(scope, force = true))
    is StreamChunk.ImageStart -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ImageDelta -> copy(metadata = metadata.scoped(scope))
    is StreamChunk.ImageSnapshot -> copy(metadata = metadata.scoped(scope))
    else -> this
}

internal fun UIMessage.withProviderScope(scope: String): UIMessage = copy(parts = parts.map { part ->
    part.withMetadata(part.metadata.scoped(scope, force = part is UIMessagePart.ServerTool))
})

/** Sanitize a request copy. Keep the stored response intact, including its original provenance.
 * Legacy untagged parts retain their previous behavior because their account cannot be inferred.
 */
internal fun List<UIMessage>.forProviderScope(scope: String): List<UIMessage> = map { message ->
    message.copy(parts = message.parts.mapNotNull { it.forProviderScope(scope) })
}

private fun UIMessagePart.forProviderScope(scope: String): UIMessagePart? {
    val origin = (metadata?.get(PROVIDER_SCOPE) as? JsonPrimitive)?.contentOrNull
    val foreign = origin != null && origin != scope
    if (foreign && this is UIMessagePart.Reasoning) return null
    if (foreign && this is UIMessagePart.ServerTool) {
        // A server-owned call ID cannot be replayed at another account. Keep its visible data
        // as historical text rather than constructing a new native tool invocation.
        return UIMessagePart.Text(buildString {
            append("[").append(toolName).append("]")
            input?.let { append("\n").append(it) }
            output?.let { append("\n").append(it) }
        })
    }
    val cleaned = if (foreign) metadata?.filterKeys { it !in PROTOCOL_STATE_KEYS && it != PROVIDER_SCOPE }
        ?.takeIf { it.isNotEmpty() }?.let(::JsonObject) else metadata
    val part = withMetadata(cleaned)
    return if (part is UIMessagePart.Tool) part.copy(output = part.output.mapNotNull { it.forProviderScope(scope) }) else part
}

@Suppress("DEPRECATION")
private fun UIMessagePart.withMetadata(value: JsonObject?): UIMessagePart {
    if (metadata == value) return this
    return when (this) {
        is UIMessagePart.Text -> copy(metadata = value)
        is UIMessagePart.Image -> copy(metadata = value)
        is UIMessagePart.Audio -> copy(metadata = value)
        is UIMessagePart.Video -> copy(metadata = value)
        is UIMessagePart.Document -> copy(metadata = value)
        is UIMessagePart.Reasoning -> copy(metadata = value)
        is UIMessagePart.Tool -> copy(metadata = value)
        is UIMessagePart.ServerTool -> copy(metadata = value)
        is UIMessagePart.ToolCall -> copy(metadata = value)
        is UIMessagePart.ToolResult -> copy(metadata = value)
        UIMessagePart.Search -> this
    }
}
