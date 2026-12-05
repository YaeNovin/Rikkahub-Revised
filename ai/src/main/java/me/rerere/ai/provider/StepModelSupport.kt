package me.rerere.ai.provider

import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel

data class StepModelSupport(val contextTokens: Int, val efforts: List<ReasoningLevel>)

fun Model.stepModelSupport(): StepModelSupport? {
    val id = parameterModelId().substringAfterLast('/').substringAfterLast(':').lowercase()
        .replace(Regex("[ ._]"), "-").replace(Regex("^step(?=\\d)"), "step-")
    val effort = when {
        Regex("^step-5-preview(?:-|$)").containsMatchIn(id) -> listOf(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH)
        Regex("^step-5(?:-|$)").containsMatchIn(id) -> listOf(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH, ReasoningLevel.XHIGH, ReasoningLevel.MAX)
        Regex("^step-3-7-flash(?:-|$)").containsMatchIn(id) -> listOf(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH)
        Regex("^step-3-5-flash(?:-|$)").containsMatchIn(id) -> listOf(ReasoningLevel.LOW, ReasoningLevel.HIGH)
        else -> return null
    }
    return StepModelSupport(if (id.startsWith("step-5")) 1_000_000 else 256_000, listOf(ReasoningLevel.AUTO) + effort)
}

/** Chat and Messages have different wire fields. No Responses endpoint is
 * advertised for Step; compatible relays retain their own transport contract. */
internal fun JsonObject.withStepModelOptions(params: TextGenerationParams, protocol: String, support: StepModelSupport): JsonObject {
    val fields = toMutableMap()
    val level = ReasoningLevelSupport(support.efforts, modelSpecific = true, compatibleEndpoint = true).coerce(params.reasoningLevel)
    val effort = if (level == ReasoningLevel.AUTO) null else level.name.lowercase()
    fields.remove("thinking"); fields.remove("reasoning_effort")
    if (protocol == "anthropic") {
        val config = (fields["output_config"] as? JsonObject).orEmpty().toMutableMap()
        config.remove("effort"); effort?.let { config["effort"] = JsonPrimitive(it) }
        if (config.isEmpty()) fields.remove("output_config") else fields["output_config"] = JsonObject(config)
    } else if (protocol == "chat") {
        effort?.let { fields["reasoning_effort"] = JsonPrimitive(it) }
        fields["reasoning_format"] = JsonPrimitive("deepseek-style")
        fields.remove("service_tier")
    } else {
        val config = (fields["reasoning"] as? JsonObject).orEmpty().toMutableMap()
        config.remove("effort"); effort?.let { config["effort"] = JsonPrimitive(it) }
        if (config.isEmpty()) fields.remove("reasoning") else fields["reasoning"] = JsonObject(config)
    }
    return JsonObject(fields)
}
