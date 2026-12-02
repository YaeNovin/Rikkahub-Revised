package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.AudioFormat
import okio.ByteString.Companion.decodeBase64

/** Do not interpret a WAV container as headerless PCM, including on compatible services. */
internal fun decodeGeminiSpeechResponse(setting: TTSProviderSetting.Gemini, body: String): List<AudioChunk> {
    val root = Json.parseToJsonElement(body).jsonObject
    check(root["error"] == null || root["error"] == JsonNull) { "Gemini 语音合成失败。" }
    val candidate = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
    val finishReason = (candidate?.get("finishReason") as? JsonPrimitive)?.contentOrNull
    check(finishReason.isNullOrEmpty() || finishReason == "STOP") { "Gemini 语音未完整生成，请检查长度或安全限制。" }
    val parts = ((candidate?.get("content") as? JsonObject)?.get("parts") as? JsonArray).orEmpty()
    var totalBytes = 0L
    val chunks = parts.mapNotNull { part ->
        val obj = part as? JsonObject ?: return@mapNotNull null
        val audio = (obj["inlineData"] ?: obj["inline_data"]) as? JsonObject ?: return@mapNotNull null
        val mime = ((audio["mimeType"] ?: audio["mime_type"]) as? JsonPrimitive)?.contentOrNull.orEmpty()
        val encoded = (audio["data"] as? JsonPrimitive)?.contentOrNull ?: error("Gemini 音频事件缺少数据。")
        check(encoded.length <= 45 * 1024 * 1024) { "单段语音过大，请缩短朗读内容。" }
        val bytes = encoded.decodeBase64()?.toByteArray() ?: error("Gemini 返回了无效音频编码。")
        check(bytes.isNotEmpty()) { "Gemini 返回了空音频。" }
        totalBytes += bytes.size
        check(totalBytes <= 32L * 1024 * 1024) { "单段语音过大，请缩短朗读内容。" }
        val container = mime.substringBefore(';').trim().lowercase()
        val format = when (container) {
            "audio/wav", "audio/x-wav", "audio/wave" -> AudioFormat.WAV
            "audio/l16", "audio/pcm" -> AudioFormat.PCM
            "audio/mpeg", "audio/mp3" -> AudioFormat.MP3
            "audio/flac" -> AudioFormat.FLAC
            "audio/ogg" -> AudioFormat.OGG
            else -> error("Gemini 返回了不支持的音频格式。")
        }
        val rate = Regex("(?:^|;)\\s*rate=(\\d+)", RegexOption.IGNORE_CASE).find(mime)?.groupValues?.get(1)?.toIntOrNull()
            ?: if (format == AudioFormat.PCM) 24000 else null
        val channels = Regex("(?:^|;)\\s*channels=(\\d+)", RegexOption.IGNORE_CASE).find(mime)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        check(rate == null || rate in 8000..192000) { "Gemini 返回了无效采样率。" }
        check(channels in 1..2) { "Gemini 返回了不支持的声道数。" }
        AudioChunk(bytes, format, rate, metadata = buildMap {
            put("provider", "gemini"); put("model", setting.model); put("voice", setting.voiceName); put("mime_type", mime)
            if (rate != null) put("sampleRate", rate.toString())
            put("channels", channels.toString())
            if (format == AudioFormat.PCM) put("bitDepth", "16")
        })
    }
    check(chunks.isNotEmpty()) { "Gemini 未返回音频，请检查型号、音色或安全限制。" }
    if (chunks.size > 1) check(chunks.all {
        it.format == AudioFormat.PCM && it.sampleRate == chunks.first().sampleRate &&
            it.metadata["channels"] == chunks.first().metadata["channels"]
    }) { "Gemini 返回的多段音频格式不兼容。" }
    return chunks.mapIndexed { index, chunk -> chunk.copy(isLast = index == chunks.lastIndex) }
}
