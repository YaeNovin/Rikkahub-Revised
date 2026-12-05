package me.rerere.ai.provider

import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel

enum class ModernVendorModel { MINIMAX_M31, MINIMAX_M4, GLM_53, KIMI_K3, KIMI_K27 }

fun Model.requiresMiniMaxAdaptiveThinking(): Boolean = modernVendorModel() in
    setOf(ModernVendorModel.MINIMAX_M31, ModernVendorModel.MINIMAX_M4)

fun Model.modernVendorModel(): ModernVendorModel? {
    val id = parameterModelId().lowercase().replace(Regex("[ ._]"), "-")
    return when {
        Regex("(?:^|[^a-z0-9])minimax-?m4(?:-|$)").containsMatchIn(id) -> ModernVendorModel.MINIMAX_M4
        Regex("(?:^|[^a-z0-9])minimax-?m3-1(?:-|$)").containsMatchIn(id) -> ModernVendorModel.MINIMAX_M31
        Regex("(?:^|[^a-z0-9])glm-5-[34](?:-|$)").containsMatchIn(id) -> ModernVendorModel.GLM_53
        Regex("(?:^|[^a-z0-9])(?:kimi-)?k3(?:-1(?:-pro)?(?:-highspeed)?)?(?:$|-)").containsMatchIn(id) -> ModernVendorModel.KIMI_K3
        Regex("(?:^|[^a-z0-9])kimi-k2-7-code(?:-|$)").containsMatchIn(id) -> ModernVendorModel.KIMI_K27
        else -> null
    }
}

fun Model.modernVendorReasoningLevels(): List<ReasoningLevel>? = when (modernVendorModel()) {
    ModernVendorModel.MINIMAX_M31, ModernVendorModel.MINIMAX_M4 -> listOf(ReasoningLevel.AUTO, ReasoningLevel.LOW, ReasoningLevel.MEDIUM,
        ReasoningLevel.HIGH, ReasoningLevel.XHIGH, ReasoningLevel.MAX)
    ModernVendorModel.GLM_53, ModernVendorModel.KIMI_K3 -> listOf(ReasoningLevel.AUTO,
        ReasoningLevel.LOW, ReasoningLevel.HIGH, ReasoningLevel.MAX)
    ModernVendorModel.KIMI_K27 -> listOf(ReasoningLevel.AUTO)
    null -> null
}

/** Contract-specific validation also applies to opaque proxy IDs resolved through displayName. */
fun JsonObject.withModernVendorOptions(params: TextGenerationParams, protocol: String): JsonObject {
    params.model.stepModelSupport()?.let { return withStepModelOptions(params, protocol, it) }
    val vendor = params.model.modernVendorModel() ?: return this
    val level = params.reasoningLevel
    val minimaxAdaptive = params.model.requiresMiniMaxAdaptiveThinking()
    val effort = when (level) {
        ReasoningLevel.AUTO -> "max"
        ReasoningLevel.OFF, ReasoningLevel.MINIMAL -> "low"
        ReasoningLevel.LOW -> "low"
        ReasoningLevel.MEDIUM -> if (minimaxAdaptive) "medium" else "high"
        ReasoningLevel.HIGH -> "high"
        ReasoningLevel.XHIGH -> if (minimaxAdaptive) "xhigh" else "max"
        ReasoningLevel.MAX -> "max"
    }
    val body = toMutableMap()
    body.remove("thinking")
    body.remove("reasoning_effort")
    if (minimaxAdaptive) {
        // M3.1/M4 always return split reasoning and do not support admission tiers.
        body.remove("service_tier")
        body.remove("reasoning_split")
        body.remove("temperature")
        body.remove("top_p")
        body.remove("top_k")
    }
    if (vendor == ModernVendorModel.KIMI_K3 || vendor == ModernVendorModel.KIMI_K27) {
        listOf("temperature", "top_p", "top_k", "n", "presence_penalty", "frequency_penalty").forEach(body::remove)
    }
    if (vendor == ModernVendorModel.KIMI_K27) {
        body.remove("reasoning")
        if ((body["tool_choice"] as? JsonPrimitive)?.contentOrNull == "required")
            body["tool_choice"] = JsonPrimitive("auto")
    }
    if (protocol == "anthropic") {
        body.remove("top_k")
        if (minimaxAdaptive) {
            body["thinking"] = buildJsonObject { put("type", "adaptive") }
            body["output_config"] = JsonObject((body["output_config"] as? JsonObject).orEmpty() + ("effort" to JsonPrimitive(effort)))
        } else if (vendor == ModernVendorModel.GLM_53) {
            body.remove("thinking") // Forced thinking is the vendor default; no Claude budget shape.
            body["output_config"] = JsonObject((body["output_config"] as? JsonObject).orEmpty() + ("effort" to JsonPrimitive(effort)))
        } else (body["output_config"] as? JsonObject)?.let { config ->
            body["output_config"] = JsonObject(config.filterKeys { it != "effort" })
        }
    } else if (protocol == "responses") {
        // Only normalize an effort already requested through the Responses contract.
        // Native vendor docs confirm Chat Completions, not every relay's Responses API.
        val reasoning = body["reasoning"] as? JsonObject
        if (minimaxAdaptive || vendor != ModernVendorModel.KIMI_K27 && reasoning?.containsKey("effort") == true)
            body["reasoning"] = JsonObject(reasoning.orEmpty() + ("effort" to JsonPrimitive(effort)))
    } else {
        if (vendor == ModernVendorModel.GLM_53) body["thinking"] = JsonObject(
            (this["thinking"] as? JsonObject).orEmpty().filterKeys { it == "clear_thinking" } + ("type" to JsonPrimitive("enabled")))
        if (vendor != ModernVendorModel.KIMI_K27) body["reasoning_effort"] = JsonPrimitive(effort)
    }
    if (vendor == ModernVendorModel.MINIMAX_M4 || vendor == ModernVendorModel.GLM_53) {
        val keys = when (protocol) {
            "responses" -> listOf("max_output_tokens")
            "anthropic" -> listOf("max_tokens")
            else -> listOf("max_completion_tokens", "max_tokens")
        }
        val cap = if (vendor == ModernVendorModel.MINIMAX_M4) 262_144 else 131_072
        keys.forEach { key -> (body[key] as? JsonPrimitive)?.intOrNull?.let { body[key] = JsonPrimitive(it.coerceIn(1, cap)) } }
    }
    return JsonObject(body)
}

internal fun knownModernVendorContext(modelId: String): Int? {
    val model = Model(modelId = modelId)
    model.stepModelSupport()?.let { return it.contextTokens }
    if (model.isMiMo26()) return 1_000_000
    if (model.isMiniMaxMultimodal()) return 1_000_000
    return when (model.modernVendorModel()) {
        ModernVendorModel.MINIMAX_M31, ModernVendorModel.MINIMAX_M4, ModernVendorModel.GLM_53 -> 1_000_000
        ModernVendorModel.KIMI_K3 -> 1_048_576
        ModernVendorModel.KIMI_K27 -> 262_144
        null -> null
    }
}
