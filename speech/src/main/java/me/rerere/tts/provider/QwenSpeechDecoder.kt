package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.AudioFormat
import okio.ByteString.Companion.decodeBase64

/** Both DashScope HTTP speech generations return 24 kHz mono PCM in SSE events. */
internal class QwenSpeechDecoder(private val model: String, private val voice: String) {
    private var completed = false
    private var receivedAudio = false

    fun decode(data: String, event: String? = null): AudioChunk? {
        check(event != "error") { "Qwen 语音服务返回流式错误，请检查模型、音色和服务权限。" }
        if (data == "[DONE]") {
            completed = true
            return null
        }
        val root = Json.parseToJsonElement(data) as? JsonObject ?: error("Qwen 语音事件格式无效。")
        val code = (root["code"] as? JsonPrimitive)?.contentOrNull
        check(code.isNullOrBlank() || code == "0" || code == "200") {
            "Qwen 语音服务拒绝了合成请求，请检查模型、音色和服务权限。"
        }
        check(root["error"] == null || root["error"] == JsonNull) { "Qwen 语音合成失败。" }
        val output = root["output"] as? JsonObject ?: return null // usage/heartbeat event
        val reason = (output["finish_reason"] as? JsonPrimitive)?.contentOrNull
        check(reason.isNullOrEmpty() || reason in listOf("null", "stop")) { "Qwen 语音流未正常完成。" }
        val audio = output["audio"] as? JsonObject
        val encoded = (audio?.get("data") as? JsonPrimitive)?.contentOrNull.orEmpty()
        check(!completed || encoded.isEmpty()) { "Qwen 语音服务在完成后继续返回音频。" }
        val bytes = if (encoded.isEmpty()) byteArrayOf() else
            encoded.decodeBase64()?.toByteArray() ?: error("Qwen 返回了无效音频编码。")
        if (bytes.isNotEmpty()) receivedAudio = true
        val last = reason == "stop"
        if (last) completed = true
        if (bytes.isEmpty() && !last) return null
        return AudioChunk(bytes, AudioFormat.PCM, sampleRate = 24000, isLast = last,
            metadata = mapOf("provider" to "qwen", "model" to model, "voice" to voice,
                "sampleRate" to "24000", "channels" to "1", "bitDepth" to "16"))
    }

    fun finish() {
        check(completed) { "Qwen 语音流提前结束，请手动重试。" }
        check(receivedAudio) { "Qwen 语音服务未返回音频，请检查模型和音色。" }
    }
}
