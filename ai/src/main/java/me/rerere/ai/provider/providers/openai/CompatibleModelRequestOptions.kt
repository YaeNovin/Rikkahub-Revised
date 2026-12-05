package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.providers.claude.isClaudeHaiku55
import me.rerere.ai.provider.providers.claude.resolveClaudeModelParameterSupport
import me.rerere.ai.provider.providers.google.gemini4DefaultThinking
import me.rerere.ai.provider.providers.google.gemini4ThinkingLevels
import me.rerere.ai.provider.ClaudeResponseFormat
import me.rerere.ai.provider.ClaudeToolChoice
import me.rerere.ai.provider.GeminiResponseMimeType
import me.rerere.ai.provider.ModelParameterFamily
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.inferParameterFamily
import me.rerere.ai.provider.parameterModelId
import me.rerere.ai.registry.ModelRegistry
import me.rerere.ai.provider.providers.google.isGemini4Model

internal fun JsonObjectBuilder.applyCompatibleGeminiChatOptions(params: TextGenerationParams) {
    if (params.model.inferParameterFamily() != ModelParameterFamily.GEMINI) return
    val options = params.geminiOptions
    val rejectsPenalties = ModelRegistry.GEMINI_3_8_FLASH.match(params.model.parameterModelId()) ||
        params.model.isGemini4Model()

    options.seed?.let { put("seed", it) }
    putStopSequences(options.stopSequences, maxCount = 5)
    if (!rejectsPenalties) {
        options.presencePenalty?.let { put("presence_penalty", it) }
        options.frequencyPenalty?.let { put("frequency_penalty", it) }
    }

    when (options.responseMimeType) {
        GeminiResponseMimeType.JSON -> putCompatibleResponseFormat(
            schema = parseSchema(options.responseJsonSchema),
            fallbackToJsonObject = true,
        )

        GeminiResponseMimeType.AUTO,
        GeminiResponseMimeType.TEXT,
        GeminiResponseMimeType.ENUM,
            -> Unit
    }
}

internal fun JsonObjectBuilder.applyCompatibleClaudeChatOptions(
    params: TextGenerationParams,
    hasFunctionTools: Boolean,
) {
    if (params.model.inferParameterFamily() != ModelParameterFamily.CLAUDE) return
    val options = params.claudeOptions

    putStopSequences(options.stopSequences, maxCount = 4)
    if (hasFunctionTools) {
        when (options.toolChoice) {
            ClaudeToolChoice.DEFAULT -> Unit
            ClaudeToolChoice.AUTO -> put("tool_choice", "auto")
            ClaudeToolChoice.ANY -> put("tool_choice", "required")
            ClaudeToolChoice.NONE -> put("tool_choice", "none")
        }
        options.parallelToolCalls.disableParallelToolUse?.let { disabled ->
            put("parallel_tool_calls", !disabled)
        }
    }
    if (options.responseFormat == ClaudeResponseFormat.JSON_SCHEMA) {
        parseSchema(options.responseJsonSchema)?.let { schema ->
            putCompatibleResponseFormat(schema = schema, fallbackToJsonObject = false)
        }
    }
}

private fun JsonObjectBuilder.putStopSequences(values: List<String>, maxCount: Int) {
    val normalized = values.map(String::trim).filter(String::isNotEmpty).distinct().take(maxCount)
    if (normalized.isEmpty()) return
    putJsonArray("stop") { normalized.forEach { add(JsonPrimitive(it)) } }
}

private fun JsonObjectBuilder.putCompatibleResponseFormat(
    schema: JsonObject?,
    fallbackToJsonObject: Boolean,
) {
    when {
        schema != null -> put("response_format", buildJsonObject {
            put("type", "json_schema")
            put("json_schema", buildJsonObject {
                put("name", "response")
                put("schema", schema)
            })
        })

        fallbackToJsonObject -> put("response_format", buildJsonObject {
            put("type", "json_object")
        })
    }
}

private fun parseSchema(raw: String): JsonObject? = raw
    .takeIf(String::isNotBlank)
    ?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }

/** Relays retain their actual deployment IDs, but still need the underlying model's limits. */
internal fun JsonObject.withCompatibleCurrentClaudeOptions(params: TextGenerationParams, responses: Boolean): JsonObject {
    val support = resolveClaudeModelParameterSupport(params.model.parameterModelId())
    val limit = support.maximumOutputTokens ?: return this
    val fields = toMutableMap()
    listOf("temperature", "top_p", "top_k", "service_tier").forEach(fields::remove)
    val key = if (responses) "max_output_tokens" else if ("max_completion_tokens" in fields) "max_completion_tokens" else "max_tokens"
    (fields[key] as? JsonPrimitive)?.intOrNull?.let { fields[key] = JsonPrimitive(it.coerceIn(1, limit)) }
    val reasoning = fields["reasoning"] as? JsonObject
    val requested = (if (responses) reasoning?.get("effort") else fields["reasoning_effort"] as? JsonPrimitive)
        ?.let { (it as? JsonPrimitive)?.contentOrNull }
    val effort = when (requested) {
        "none" -> if (support.requiresAdaptiveThinking) support.defaultEffort else "none"
        "low", "medium", "high", "xhigh", "max" -> requested
        "minimal" -> "low"
        null -> when (params.reasoningLevel) {
            ReasoningLevel.AUTO -> null
            ReasoningLevel.OFF -> if (support.requiresAdaptiveThinking) support.defaultEffort else "none"
            ReasoningLevel.MINIMAL -> "low"
            else -> params.reasoningLevel.effort
        }
        else -> support.defaultEffort
    }
    if (effort != null) {
        if (responses) fields["reasoning"] = JsonObject(reasoning.orEmpty() + ("effort" to JsonPrimitive(effort)))
        else fields["reasoning_effort"] = JsonPrimitive(effort)
    }
    if (!support.supportsForcedToolChoice && (fields["tool_choice"] == JsonPrimitive("required") || fields["tool_choice"] is JsonObject))
        fields["tool_choice"] = JsonPrimitive("auto")
    return JsonObject(fields)
}

internal fun JsonObject.withCompatibleGemini4ResponsesOptions(params: TextGenerationParams): JsonObject {
    if (!params.model.isGemini4Model()) return this
    val reasoning = this["reasoning"] as? JsonObject
    val requested = (reasoning?.get("effort") as? JsonPrimitive)?.contentOrNull
    val effort = requested?.takeIf { it in params.model.gemini4ThinkingLevels() }
        ?: params.reasoningLevel.effort.takeIf { it in params.model.gemini4ThinkingLevels() }
        ?: params.model.gemini4DefaultThinking()
    return JsonObject(filterKeys { it !in setOf("temperature", "top_p", "top_k", "n", "presence_penalty",
        "frequency_penalty", "cachedContent", "cached_content", "reasoning_effort") } +
        ("reasoning" to JsonObject(reasoning.orEmpty() + ("effort" to JsonPrimitive(effort)))))
}
