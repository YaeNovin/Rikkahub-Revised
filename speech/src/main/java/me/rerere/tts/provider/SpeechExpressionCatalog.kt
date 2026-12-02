package me.rerere.tts.provider

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Examples are prompts, not allowed-value lists. Only documented enum fields are restrictive. */
@Serializable
internal data class SpeechExpressionProfile(
    @SerialName("delivery_examples") val deliveryExamples: List<String> = emptyList(),
    @SerialName("tag_examples") val tagExamples: List<String> = emptyList(),
    @SerialName("singing_examples") val singingExamples: List<String> = emptyList(),
    @SerialName("emotion_values") val emotionValues: List<String> = emptyList(),
    @SerialName("custom_tags") val customTags: Boolean = false,
    val references: List<String> = emptyList(),
    @SerialName("builtin_voices") val builtInVoices: List<String> = emptyList(),
)

@Serializable
private data class SpeechExpressionCatalogData(
    val version: Int,
    val reviewed: String,
    val profiles: Map<String, SpeechExpressionProfile>,
)

internal object SpeechExpressionCatalog {
    private val catalogJson = Json { ignoreUnknownKeys = true }
    private val data by lazy {
        runCatching {
            val input = checkNotNull(javaClass.getResourceAsStream("/speech-expression-profiles.json"))
            input.bufferedReader(Charsets.UTF_8).use {
                catalogJson.decodeFromString<SpeechExpressionCatalogData>(it.readText())
            }
        }.getOrNull()
    }
    val available: Boolean get() = data?.version == 1
    val reviewed: String? get() = data?.reviewed
    fun profile(id: String): SpeechExpressionProfile = if (available) data?.profiles?.get(id) ?: SpeechExpressionProfile() else SpeechExpressionProfile()

    fun miniMaxProfile(model: String): SpeechExpressionProfile {
        val id = model.trim().substringAfterLast('/').lowercase()
        if (id !in SpeechModels.miniMax) return SpeechExpressionProfile()
        return profile(when {
            id.startsWith("speech-2.6-") -> "minimax.2.6"
            id.startsWith("speech-2.8-") -> "minimax.2.8"
            else -> "minimax.pause"
        })
    }
}

internal fun SpeechToolCapabilities.expressionProfile(): SpeechExpressionProfile {
    if (!recognized) return SpeechExpressionProfile()
    return when (provider) {
        "minimax" -> SpeechExpressionCatalog.miniMaxProfile(model)
        "openai" -> SpeechExpressionCatalog.profile(if (delivery == SpeechDelivery.INSTRUCTIONS) "openai.instructions" else "openai.legacy")
        "google" -> SpeechExpressionCatalog.profile(when (delivery) {
            SpeechDelivery.GEMINI_METADATA -> "google.metadata"
            SpeechDelivery.GEMINI_PROMPT -> "google.prompt"
            else -> ""
        })
        "mimo" -> SpeechExpressionCatalog.profile("mimo.expressive")
        "step" -> SpeechExpressionCatalog.profile(if (delivery == SpeechDelivery.STEP_INSTRUCTION) "step.instruction" else "")
        "qwen" -> SpeechExpressionCatalog.profile(if (delivery == SpeechDelivery.QWEN_INSTRUCTION) "qwen.instruction" else "")
        "elevenlabs" -> SpeechExpressionCatalog.profile(if (markup == SpeechMarkup.SQUARE) "eleven.audio_tags" else "eleven.break")
        "fish" -> SpeechExpressionCatalog.profile(if (markup == SpeechMarkup.SQUARE) "fish.s2" else "fish.s1")
        "groq" -> SpeechExpressionCatalog.profile(if (markup == SpeechMarkup.SQUARE) "groq.english" else "")
        "xai" -> SpeechExpressionCatalog.profile("xai.native")
        else -> SpeechExpressionProfile()
    }
}
