package me.rerere.tts.provider

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.security.MessageDigest

private const val MODEL_METADATA_TTL_MS = 24L * 60 * 60 * 1000

/** Only documented model fields, never arbitrary descriptions, endpoints or credentials. */
@Serializable
data class SpeechModelMetadata(
    val modelId: String,
    val sourceBinding: String,
    val retrievedAtMillis: Long,
    val canDoTextToSpeech: Boolean? = null,
    val canUseStyle: Boolean? = null,
    val canUseSpeakerBoost: Boolean? = null,
    val maximumTextLength: Int? = null,
    val languages: List<String> = emptyList(),
) {
    override fun toString() = "SpeechModelMetadata(modelId=$modelId)"

    fun matches(source: SpeechModelSource, model: String, now: Long = System.currentTimeMillis()): Boolean =
        source.service == SpeechModelService.ELEVENLABS && modelId == model.trim() &&
            sourceBinding == source.metadataBinding() && retrievedAtMillis > 0 && now >= retrievedAtMillis && now - retrievedAtMillis <= MODEL_METADATA_TTL_MS

    fun manifest(): JsonObject = buildJsonObject {
        put("source", "configured_provider_model_api")
        put("retrieved_at_epoch_ms", retrievedAtMillis)
        canDoTextToSpeech?.let { put("can_do_text_to_speech", it) }
        canUseStyle?.let { put("can_use_style", it) }
        canUseSpeakerBoost?.let { put("can_use_speaker_boost", it) }
        maximumTextLength?.let { put("maximum_text_length_per_request", it) }
        if (languages.isNotEmpty()) put("languages", JsonArray(languages.map(::JsonPrimitive)))
        put("style_field_meaning", "can_use_style refers to the numeric voice_settings.style setting; it is not an emotion list or evidence of natural-language direction support.")
        put("role", "Availability and per-request length constraints. Advanced expression syntax still follows the documented model profile and the current tool schema.")
    }
}

/** Binding is local only. Changes of account, origin or route invalidate the saved metadata. */
internal fun SpeechModelSource.metadataBinding(): String {
    val bytes = MessageDigest.getInstance("SHA-256")
        .digest(listOf(service.name, baseUrl.trim().trimEnd('/'), apiKey.trim()).joinToString("\u0000").toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(bytes.size * 2) { bytes.forEach { byte ->
        val value = byte.toInt() and 0xff
        append(hex[value ushr 4]); append(hex[value and 15])
    } }
}

internal fun readSpeechModelMetadata(
    entries: List<JsonObject>, source: SpeechModelSource, now: Long = System.currentTimeMillis(),
): List<SpeechModelMetadata> {
    if (source.service != SpeechModelService.ELEVENLABS) return emptyList()
    val binding = source.metadataBinding()
    return entries.mapNotNull { entry ->
        val id = speechModelId(entry, source.service) ?: return@mapNotNull null
        fun flag(name: String) = (entry[name] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        val canTts = flag("can_do_text_to_speech")
        val style = flag("can_use_style")
        val boost = flag("can_use_speaker_boost")
        // Deprecated free/subscribed limits are explicitly not enforced by ElevenLabs.
        val limit = (entry["maximum_text_length_per_request"] as? JsonPrimitive)?.takeUnless { it.isString }
            ?.intOrNull?.takeIf { it in 8..1_000_000 }
        val languages = (entry["languages"] as? JsonArray).orEmpty().mapNotNull {
            ((it as? JsonObject)?.get("language_id") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                ?.takeIf { code -> code.matches(Regex("[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*")) }
        }.distinct().take(128)
        if (canTts == null && style == null && boost == null && limit == null && languages.isEmpty()) return@mapNotNull null
        SpeechModelMetadata(id, binding, now, canTts, style, boost, limit, languages)
    }.distinctBy { it.modelId }
}

fun TTSProviderSetting.ElevenLabs.currentModelMetadata(now: Long = System.currentTimeMillis()): SpeechModelMetadata? =
    modelMetadata?.takeIf { it.matches(requireNotNull(speechModelSource()), model, now) }
