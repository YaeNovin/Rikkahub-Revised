package me.rerere.ai.provider

import kotlinx.serialization.json.*
import kotlinx.serialization.Serializable
import me.rerere.ai.core.ReasoningLevel
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class HunyuanModel { HY3, HY4_PREVIEW, HY4, TRANSLATION }

@Serializable
data class HunyuanGenerationOptions(
    val preservedThinking: HunyuanToggle = HunyuanToggle.DEFAULT,
    val toolChoice: HunyuanToolChoice = HunyuanToolChoice.DEFAULT,
    val responseFormat: HunyuanResponseFormat = HunyuanResponseFormat.AUTO,
    val responseJsonSchema: String = "",
)
@Serializable enum class HunyuanToggle(val apiValue: Boolean?) { DEFAULT(null), ENABLED(true), DISABLED(false) }
@Serializable enum class HunyuanToolChoice(val apiValue: String?) { DEFAULT(null), AUTO("auto"), NONE("none") }
@Serializable enum class HunyuanResponseFormat { AUTO, TEXT, JSON_OBJECT, JSON_SCHEMA }

fun Model.hunyuanModel(): HunyuanModel? {
    val id = parameterModelId().substringAfterLast('/').substringAfterLast(':').lowercase()
        .replace(Regex("[ ._]+"), "-")
        .replace(Regex("^(?:腾讯-?)?混元-?(?:hy)?"), "hy")
        .removePrefix("tencent-")
    return when {
        Regex("^hy-mt[23]-(?:pro|plus|lite)$").matches(id) -> HunyuanModel.TRANSLATION
        Regex("^(?:hy|hunyuan|混元)-?4-preview(?:-|$)").containsMatchIn(id) -> HunyuanModel.HY4_PREVIEW
        Regex("^(?:hy|hunyuan|混元)-?4(?:-flash)?$").matches(id) -> HunyuanModel.HY4
        Regex("^(?:hy|hunyuan|混元)-?3$").matches(id) -> HunyuanModel.HY3
        else -> null
    }
}

// Exact owned hosts only: do not send a credential or native extension to a lookalike domain.
fun isTencentTokenHub(baseUrl: String): Boolean = baseUrl.toHttpUrlOrNull()?.host in setOf(
    "tokenhub.tencentmaas.com", "tokenhub-intl.tencentcloudmaas.com",
)

internal fun knownHunyuanContext(modelId: String): Int? = when (Model(modelId = modelId).hunyuanModel()) {
    HunyuanModel.HY3 -> 256_000
    HunyuanModel.HY4, HunyuanModel.HY4_PREVIEW -> 1_000_000
    HunyuanModel.TRANSLATION -> 8_000
    null -> null
}

/** TokenHub's model-specific effort values differ from OpenAI's general vocabulary. */
internal fun JsonObject.withHunyuanOptions(params: TextGenerationParams, baseUrl: String, protocol: String): JsonObject {
    if (!isTencentTokenHub(baseUrl)) return this
    val model = params.model.hunyuanModel() ?: return this
    val fields = toMutableMap()
    if (model == HunyuanModel.TRANSLATION) {
        listOf("thinking", "reasoning", "reasoning_effort", "tools", "tool_choice", "preserved_thinking", "parallel_tool_calls").forEach(fields::remove)
        val key = if (protocol == "responses") "max_output_tokens" else "max_tokens"
        (fields[key] as? JsonPrimitive)?.intOrNull?.let { fields[key] = JsonPrimitive(it.coerceIn(1, 4_000)) }
        return JsonObject(fields)
    }
    val options = params.hunyuanOptions
    val reasoning = fields["reasoning"] as? JsonObject
    val config = fields["output_config"] as? JsonObject
    val thinking = fields["thinking"] as? JsonObject
    val requested = (when (protocol) {
        "responses" -> reasoning?.get("effort")
        "anthropic" -> config?.get("effort")
        else -> fields["reasoning_effort"]
    } as? JsonPrimitive)?.contentOrNull
    val disabled = params.reasoningLevel == ReasoningLevel.OFF || requested in setOf("none", "no_think") ||
        thinking?.get("type") == JsonPrimitive("disabled")
    val hasTools = (fields["tools"] as? JsonArray)?.isNotEmpty() == true
    val low = requested == "low" || requested == null && params.reasoningLevel in setOf(ReasoningLevel.LOW, ReasoningLevel.MINIMAL)
    val effort = when {
        disabled -> if (model == HunyuanModel.HY4 && protocol == "chat") "no_think" else "none"
        model == HunyuanModel.HY3 && low && !hasTools -> "low"
        else -> "high"
    }
    listOf("reasoning_effort", "thinking", "enable_thinking", "thinking_budget", "service_tier").forEach(fields::remove)
    when (protocol) {
        "responses" -> {
            fields["reasoning"] = JsonObject(reasoning.orEmpty() + buildJsonObject {
                put("effort", effort)
                options.preservedThinking.apiValue?.let { put("preserved_thinking", it) }
            })
            fields.remove("preserved_thinking")
        }
        "anthropic" -> {
            fields.remove("reasoning")
            fields["thinking"] = buildJsonObject { put("type", if (disabled) "disabled" else "enabled") }
            if (disabled) {
                val remaining = config.orEmpty() - "effort"
                if (remaining.isEmpty()) fields.remove("output_config") else fields["output_config"] = JsonObject(remaining)
            }
            else fields["output_config"] = JsonObject(config.orEmpty() + ("effort" to JsonPrimitive(effort)))
        }
        else -> {
            fields.remove("reasoning")
            fields["reasoning_effort"] = JsonPrimitive(effort)
            fields["max_completion_tokens"]?.let { fields["max_tokens"] = it }
            fields.remove("max_completion_tokens")
            options.preservedThinking.apiValue?.let { fields["preserved_thinking"] = JsonPrimitive(it) }
        }
    }
    if ((fields["tools"] as? JsonArray)?.isNotEmpty() == true) options.toolChoice.apiValue?.let { choice ->
        fields["tool_choice"] = if (protocol == "anthropic") buildJsonObject { put("type", choice) } else JsonPrimitive(choice)
    }
    if (options.responseFormat != HunyuanResponseFormat.AUTO) {
        val type = when (options.responseFormat) {
            HunyuanResponseFormat.JSON_SCHEMA -> "json_schema"
            HunyuanResponseFormat.JSON_OBJECT -> "json_object"
            else -> "text"
        }
        val schema = if (type == "json_schema") parseOutputSchema(options.responseJsonSchema) else null
        if (protocol == "anthropic") {
            if (schema != null) fields["output_config"] = JsonObject((fields["output_config"] as? JsonObject).orEmpty() +
                ("format" to buildJsonObject { put("type", type); put("schema", schema) }))
        } else {
            val format = buildJsonObject {
                put("type", type)
                if (schema != null) {
                    if (protocol == "responses") { put("name", "response"); put("schema", schema) }
                    else put("json_schema", buildJsonObject { put("name", "response"); put("schema", schema) })
                }
            }
            if (protocol == "responses") fields["text"] = JsonObject((fields["text"] as? JsonObject).orEmpty() + ("format" to format))
            else fields["response_format"] = format
        }
    }
    val limitKey = if (protocol == "responses") "max_output_tokens" else "max_tokens"
    (fields[limitKey] as? JsonPrimitive)?.intOrNull?.let {
        fields[limitKey] = JsonPrimitive(it.coerceIn(1, if (model == HunyuanModel.HY3) 128_000 else 64_000))
    }
    return JsonObject(fields)
}

fun Request.Builder.withHunyuanHeaders(baseUrl: String, params: TextGenerationParams): Request.Builder {
    if (isTencentTokenHub(baseUrl) && params.model.hunyuanModel() in setOf(HunyuanModel.HY3, HunyuanModel.HY4, HunyuanModel.HY4_PREVIEW))
        params.hunyuanOptions.preservedThinking.apiValue?.let { header("HY-Preserved-Thinking", it.toString()) }
    return this
}
