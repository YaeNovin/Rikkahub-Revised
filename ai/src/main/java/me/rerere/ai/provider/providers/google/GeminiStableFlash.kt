package me.rerere.ai.provider.providers.google

import kotlinx.serialization.json.*
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.normalizedModelIdentity
import me.rerere.ai.provider.parameterModelId

fun Model.hasStrictGeminiFlashSampling(): Boolean = parameterModelId().normalizedModelIdentity()
    .let { Regex("^gemini-3[.-](?:6-flash|5-flash-lite)(?:-|$)").containsMatchIn(it) }

/** The stable Flash releases reject old sampling fields and assistant prefills. */
internal fun JsonObject.withStableGeminiFlashContract(model: Model): JsonObject {
    if (!model.hasStrictGeminiFlashSampling()) return this
    val generation = this["generationConfig"] as? JsonObject ?: JsonObject(emptyMap())
    val fields = generation.toMutableMap()
    listOf("temperature", "topP", "topK", "top_p", "top_k", "candidateCount", "candidate_count").forEach(fields::remove)
    (fields["maxOutputTokens"] as? JsonPrimitive)?.intOrNull?.let { fields["maxOutputTokens"] = JsonPrimitive(it.coerceIn(1, 65_536)) }
    val thinking = fields["thinkingConfig"] as? JsonObject
    if (thinking != null) fields["thinkingConfig"] = JsonObject(thinking - "thinkingBudget" - "thinking_budget")
    val body = toMutableMap()
    body["generationConfig"] = JsonObject(fields)
    val contents = body["contents"] as? JsonArray
    val last = contents?.lastOrNull() as? JsonObject
    val parts = (last?.get("parts") as? JsonArray).orEmpty()
    if (last?.get("role") == JsonPrimitive("model") && parts.any { (it as? JsonObject)?.containsKey("text") == true } &&
        parts.none { (it as? JsonObject)?.containsKey("functionCall") == true }) {
        body["contents"] = JsonArray(contents + buildJsonObject {
            put("role", "user"); putJsonArray("parts") { add(buildJsonObject { put("text", "Continue from the previous response without repeating it.") }) }
        })
    }
    return JsonObject(body)
}
