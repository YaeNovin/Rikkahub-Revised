package me.rerere.ai.provider

import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel

/** Agnes uses enable_thinking, not OpenAI reasoning_effort or Gemini thinkingConfig.
 * Responses currently documents only the output budget, so no thinking control is invented. */
internal fun JsonObject.withAgnesRequestOptions(params: TextGenerationParams, protocol: String): JsonObject {
    val spec = params.model.agnesModelSpec() ?: return this
    val body = toMutableMap()
    body.remove("reasoning_effort")
    body.remove("reasoning")
    val tokenKey = if (protocol == "responses") "max_output_tokens" else "max_tokens"
    val tokens = (body[tokenKey] as? JsonPrimitive)?.intOrNull
        ?: (body.remove("max_completion_tokens") as? JsonPrimitive)?.intOrNull
    body.remove("max_completion_tokens")
    tokens?.let { body[tokenKey] = JsonPrimitive(it.coerceIn(1, spec.maxOutput)) }
    if (protocol == "chat" && (body["tools"] as? JsonArray)?.isNotEmpty() == true) {
        params.openAIOptions.toolChoice.apiValue?.let { body["tool_choice"] = JsonPrimitive(it) }
    }
    if (protocol == "chat" && params.reasoningLevel != ReasoningLevel.AUTO) {
        val template = (body["chat_template_kwargs"] as? JsonObject).orEmpty()
        body["chat_template_kwargs"] = JsonObject(template + ("enable_thinking" to JsonPrimitive(params.reasoningLevel != ReasoningLevel.OFF)))
    }
    if (protocol == "messages" && params.reasoningLevel != ReasoningLevel.AUTO) {
        body.remove("output_config")
        val enabled = params.reasoningLevel != ReasoningLevel.OFF && (tokens ?: 64_000) > 1024
        body["thinking"] = buildJsonObject {
            put("type", if (enabled) "enabled" else "disabled")
            if (enabled) put("budget_tokens", 2048.coerceAtMost((tokens ?: 64_000) - 1))
        }
    }
    return JsonObject(body)
}
