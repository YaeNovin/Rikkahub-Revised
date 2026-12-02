package me.rerere.tts.provider

import me.rerere.tts.model.AudioFormat

fun binarySpeechFormat(format: String): AudioFormat = when (format.lowercase()) {
    "mp3" -> AudioFormat.MP3
    "wav" -> AudioFormat.WAV
    "pcm", "pcm16" -> AudioFormat.PCM
    "flac" -> AudioFormat.FLAC
    "opus" -> AudioFormat.OPUS
    "ogg" -> AudioFormat.OGG
    "aac" -> AudioFormat.AAC
    else -> error("不支持所选语音格式，请重新选择。")
}

/** Keep the configured host and gateway prefix; tolerate a full endpoint or an existing /v1. */
fun speechEndpoint(baseUrl: String, route: String): String {
    val base = baseUrl.trim().trimEnd('/')
    return when {
        base.endsWith(route) -> base
        route.startsWith("/v1/") && base.endsWith("/v1") -> base + route.removePrefix("/v1")
        else -> base + route
    }
}

fun TTSProviderSetting.OpenAI.builtInSpeechVoices(): List<String> {
    val caps = speechToolCapabilities()
    if (!caps.recognized) return emptyList()
    val profile = if (caps.delivery == SpeechDelivery.INSTRUCTIONS) "openai.instructions" else "openai.legacy"
    return SpeechExpressionCatalog.profile(profile).builtInVoices
}

fun TTSProviderSetting.MiniMax.supportsQualityNormalization(): Boolean =
    !streaming && capabilities().recognized && model.trim().substringAfterLast('/').let { it.startsWith("speech-2.6-") || it.startsWith("speech-2.8-") }
