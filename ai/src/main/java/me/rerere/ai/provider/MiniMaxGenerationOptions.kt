package me.rerere.ai.provider

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel

@Serializable
data class MiniMaxGenerationOptions(
    val thinking: MiniMaxThinking = MiniMaxThinking.AUTO,
    val serviceTier: MiniMaxServiceTier = MiniMaxServiceTier.AUTO,
    val reasoningSplit: Boolean? = null,
    val mediaDetail: MiniMaxMediaDetail = MiniMaxMediaDetail.AUTO,
    val maxLongSidePixel: Int? = null,
    val videoFps: Float? = null,
)

@Serializable enum class MiniMaxMediaDetail(val apiValue: String?) { AUTO(null), LOW("low"), DEFAULT("default"), HIGH("high") }

@Serializable enum class MiniMaxThinking(val apiValue: String?) { AUTO(null), ADAPTIVE("adaptive"), DISABLED("disabled") }
@Serializable enum class MiniMaxServiceTier(val apiValue: String?) { AUTO(null), STANDARD("standard"), PRIORITY("priority") }

fun Model.isMiniMaxM3(): Boolean = inferParameterFamily() == ModelParameterFamily.MINIMAX &&
    Regex("(?:^|[^a-z0-9])minimax-?m3(?:-|$)").containsMatchIn(parameterModelId().lowercase().replace(Regex("[ ._]"), "-"))

fun Model.isMiniMaxMultimodal(): Boolean = isMiniMaxM3() || modernVendorModel() == ModernVendorModel.MINIMAX_M4

/** M3/M4 contracts. Only each protocol's documented parameters are emitted. */
fun JsonObject.withMiniMaxOptions(params: TextGenerationParams, protocol: String): JsonObject {
    if (!params.model.isMiniMaxMultimodal()) return this
    val options = params.miniMaxOptions
    val flash = params.model.requiresMiniMaxAdaptiveThinking()
    if (protocol == "responses") {
        if (flash) return this
        val fields = toMutableMap()
        val effort = when (options.thinking) {
            MiniMaxThinking.ADAPTIVE -> "high"
            MiniMaxThinking.DISABLED -> "none"
            MiniMaxThinking.AUTO -> if (params.reasoningLevel == ReasoningLevel.AUTO) null else if (params.reasoningLevel == ReasoningLevel.OFF) "none" else "high"
        }
        if (effort != null) fields["reasoning"] = JsonObject((fields["reasoning"] as? JsonObject).orEmpty() + ("effort" to JsonPrimitive(effort)))
        return JsonObject(fields)
    }
    return JsonObject(toMutableMap().apply {
        listOf("temperature", "top_p", "top_k").forEach(::remove)
        if (!flash) {
            remove("reasoning_effort")
            remove("reasoning")
            (get("output_config") as? JsonObject)?.let { put("output_config", JsonObject(it - "effort")) }
            val thinking = options.thinking.apiValue ?: when (params.reasoningLevel) {
                ReasoningLevel.OFF -> "disabled"
                ReasoningLevel.AUTO -> null
                else -> "adaptive"
            }
            thinking?.let { put("thinking", buildJsonObject { put("type", it) }) }
            options.serviceTier.apiValue?.let { put("service_tier", JsonPrimitive(it)) }
            if (protocol == "chat") options.reasoningSplit?.let { put("reasoning_split", JsonPrimitive(it)) }
        }
        if (protocol == "anthropic") {
            remove("reasoning_split")
            if (get("tool_choice") != null) put("tool_choice", buildJsonObject { put("type", "auto") })
        }
    }).withMiniMaxMediaOptions(params, protocol)
}

/** Provider-native media controls belong to source/image_url/video_url, never the root body. */
internal fun JsonObject.withMiniMaxMediaOptions(params: TextGenerationParams, protocol: String): JsonObject {
    val options = params.miniMaxOptions
    val messages = this["messages"] as? JsonArray ?: return this
    val updated = messages.map { value ->
        val message = value as? JsonObject ?: return@map value
        val content = message["content"] as? JsonArray ?: return@map value
        JsonObject(message + ("content" to JsonArray(content.map partMap@ { partValue ->
            val part = partValue as? JsonObject ?: return@partMap partValue
            val type = (part["type"] as? JsonPrimitive)?.contentOrNull
            val key = when {
                protocol == "anthropic" && type in setOf("image", "video") -> "source"
                protocol == "chat" && type in setOf("image_url", "video_url") -> type!!
                else -> return@partMap partValue
            }
            val source = part[key] as? JsonObject ?: return@partMap partValue
            val controls = buildJsonObject {
                options.mediaDetail.apiValue?.let { put("detail", it) }
                options.maxLongSidePixel?.takeIf { it > 0 }?.let { put("max_long_side_pixel", it) }
                if (type in setOf("video", "video_url")) options.videoFps?.takeIf { it.isFinite() && it in .2f..5f }?.let { put("fps", it) }
            }
            JsonObject(part + (key to JsonObject(source + controls)))
        })))
    }
    return JsonObject(this + ("messages" to JsonArray(updated)))
}
