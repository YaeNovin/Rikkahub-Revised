package me.rerere.ai.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.providers.google.isGeminiModel
import me.rerere.ai.ui.*

internal class ToolHistoryContextException(message: String, val requestHistory: Boolean = true) : IllegalArgumentException(message)

private val HISTORY_BODY_FIELDS = setOf("contents", "messages", "input", "previous_response_id", "previous_interaction_id",
    "continuation_token", "cachedContent", "cached_content")
private val OPAQUE_FIELDS = setOf("signature", "thoughtSignature", "functionCallId", "reasoning_id", "encrypted_content",
    "openrouter_reasoning_details", "google_interaction_step", "google_interaction_step_key", "rikkahub_provider_scope",
    "server_tool_protocol", "server_tool_call", "server_tool_call_index", "server_tool_result", "server_tool_result_index")

/** Repairs only outgoing history. Never executes tools, replaces settings, or changes stored messages. */
internal class ToolHistoryRecovery {
    private data class Plan(val calls: Map<kotlin.uuid.Uuid, Set<String>>, val states: Map<kotlin.uuid.Uuid, Set<String>>)
    private val plans = LinkedHashMap<String, Plan>(16, .75f, true)
    private fun key(setting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams): String = gatewayHash(
        "${setting.requestSessionScope(params.model)}|${params.conversationKey ?: messages.firstOrNull { it.role == MessageRole.USER }?.id}|" +
            params.customBody.filter { it.enabled && it.key in HISTORY_BODY_FIELDS }.toString())
    private fun plan(messages: List<UIMessage>): Plan = Plan(messages.associate { message -> message.id to message.parts.mapNotNull { part -> when (part) {
        is UIMessagePart.Tool -> part.toolCallId
        is UIMessagePart.ServerTool -> part.toolCallId
        else -> null
    } }.toSet() }, messages.filter { it.role == MessageRole.ASSISTANT }.associate { message ->
        message.id to message.parts.map { it.stateKey() }.toSet()
    })
    private fun remember(key: String, value: Plan) = synchronized(plans) {
        plans[key] = value
        if (plans.size > 64) plans.remove(plans.keys.first())
    }
    private fun repairable(error: Exception): Boolean {
        if (error is CancellationException) return false
        if (error is ToolHistoryContextException) return error.requestHistory
        if (error.providerStatusCode() !in setOf(400, 422)) return false
        val text = generateSequence<Throwable>(error) { it.cause }.take(8).mapNotNull { it.message }.joinToString(" ").lowercase()
        return listOf("functionresponse", "function_response", "function_result", "tool_call_id", "thoughtsignature", "thought_signature").any(text::contains) &&
            listOf("match", "missing", "invalid", "refer", "required", "must", "number", "count", "expected").any(text::contains)
    }
    private fun prepare(messages: List<UIMessage>, params: TextGenerationParams, plan: Plan?): Pair<List<UIMessage>, TextGenerationParams> =
        if (plan == null) messages to params else messages.map { message ->
            message.copy(parts = message.parts.flatMap { it.asHistory(plan.calls[message.id].orEmpty(), it.stateKey() in plan.states[message.id].orEmpty()) })
        } to params.copy(customBody = params.customBody.filterNot { it.key in HISTORY_BODY_FIELDS }, toolContextRecovery = true)

    suspend fun generate(setting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams,
        request: suspend (List<UIMessage>, TextGenerationParams) -> TextGenerationResult): TextGenerationResult {
        if (!params.model.isGeminiModel()) return request(messages, params)
        val key = key(setting, messages, params)
        val original = prepare(messages, params, synchronized(plans) { plans[key] })
        try { return request(original.first, original.second) } catch (error: Exception) {
            if (!repairable(error)) throw error
            val plan = plan(messages)
            val repaired = prepare(messages, params, plan)
            if (repaired.first == original.first && repaired.second.customBody == original.second.customBody) throw error
            remember(key, plan)
            return request(repaired.first, repaired.second)
        }
    }

    fun stream(setting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams,
        request: suspend (List<UIMessage>, TextGenerationParams) -> Flow<StreamChunk>): Flow<StreamChunk> = flow {
        if (!params.model.isGeminiModel()) { emitAll(request(messages, params)); return@flow }
        val key = key(setting, messages, params)
        val original = prepare(messages, params, synchronized(plans) { plans[key] })
        var visibleOutput = false
        try {
            request(original.first, original.second).collect { chunk ->
                if (chunk !is StreamChunk.Usage) visibleOutput = true
                emit(chunk)
            }
        } catch (error: Exception) {
            if (visibleOutput || !repairable(error)) throw error
            val plan = plan(messages)
            val repaired = prepare(messages, params, plan)
            if (repaired.first == original.first && repaired.second.customBody == original.second.customBody) throw error
            remember(key, plan)
            emitAll(request(repaired.first, repaired.second))
        }
    }
}

private fun JsonObject?.withoutOpaqueState() = this?.filterKeys { it !in OPAQUE_FIELDS }?.takeIf { it.isNotEmpty() }?.let(::JsonObject)
private fun UIMessagePart.stateKey(): String = metadata?.let { gatewayHash(it.toString()) } ?: "none"
private fun UIMessagePart.asHistory(calls: Set<String>, clearState: Boolean): List<UIMessagePart> {
    if (this is UIMessagePart.Tool && toolCallId in calls) {
        val text = buildJsonObject {
            put("type", "historical_tool_record"); put("tool", toolName)
            put("status", if (isExecuted) "completed" else "not_executed")
            put("arguments", input); put("text_results", JsonArray(output.filterIsInstance<UIMessagePart.Text>().map { JsonPrimitive(it.text) }))
            put("note", "Historical context only; do not repeat completed actions. No new tool execution is requested here.")
        }
        return listOf(UIMessagePart.Text(text.toString())) + output.filterNot { it is UIMessagePart.Text }.flatMap { it.asHistory(calls, true) }
    }
    if (this is UIMessagePart.ServerTool && toolCallId in calls) return listOf(UIMessagePart.Text(buildJsonObject {
        put("type", "historical_server_tool_record"); put("tool", toolName); put("status", status.name.lowercase())
        input?.let { put("input", it) }; output?.let { put("result", it) }
    }.toString()))
    if (!clearState) return listOf(this)
    val clean = metadata.withoutOpaqueState()
    return when (this) {
        is UIMessagePart.Text -> listOf(copy(metadata = clean))
        is UIMessagePart.Image -> listOf(copy(metadata = clean))
        is UIMessagePart.Video -> listOf(copy(metadata = clean))
        is UIMessagePart.Audio -> listOf(copy(metadata = clean))
        is UIMessagePart.Document -> listOf(copy(metadata = clean))
        is UIMessagePart.Reasoning -> emptyList()
        else -> listOf(this) // New calls made after recovery keep their own IDs and signatures.
    }
}
