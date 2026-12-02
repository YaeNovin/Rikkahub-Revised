package me.rerere.tts.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

@Serializable
data class TTSRequest(
    val text: String,
    val delivery: String? = null,
    val emotion: String? = null,
    val speed: Float? = null,
    /** Semitones relative to the normal pitch; converted for Android's ratio API. */
    val pitch: Int? = null,
    val volume: Float? = null,
    val normalization: String? = null,
    /** ElevenLabs' numeric exaggeration, independent from natural-language delivery. */
    val style: Float? = null,
    @SerialName("speaker_boost") val speakerBoost: Boolean? = null,
    @SerialName("text_format") val textFormat: SpeechTextFormat = SpeechTextFormat.PLAIN,
)

@Serializable
enum class SpeechTextFormat {
    @SerialName("plain") PLAIN,
    @SerialName("provider_markup") PROVIDER_MARKUP,
}

@Serializable
enum class AudioFormat {
    MP3,
    WAV,
    OGG,
    AAC,
    OPUS,
    PCM,
    FLAC,
    MULAW
}
