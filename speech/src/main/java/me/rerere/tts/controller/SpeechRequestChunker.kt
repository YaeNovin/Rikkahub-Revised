package me.rerere.tts.controller

import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.*

/** Preserve per-call options on every network request, not only the first chunk. */
fun splitSpeechRequest(setting: TTSProviderSetting, input: TTSRequest): List<TtsChunk> {
    val request = setting.resolveSpeechRequest(input).request
    val caps = setting.speechToolCapabilities()
    val initialStyle = if (caps.markup == SpeechMarkup.MIMO && request.textFormat == SpeechTextFormat.PROVIDER_MARKUP) {
        Regex("""^(\([^\)\n]{1,128}\)|（[^）\n]{1,128}）)""").find(request.text)?.value.orEmpty()
    } else ""
    val text = request.text.removePrefix(initialStyle)
    val wrapped = request.textFormat == SpeechTextFormat.PROVIDER_MARKUP && caps.markup == SpeechMarkup.XAI
    val chunkSize = minOf(160, caps.maxTextChars - speechCuePrefix(setting, request).length - initialStyle.length - if (wrapped) 80 else 0)
    require(chunkSize >= 8) { "语音控制信息过长，请缩短风格说明。" }
    val activeWrappers = mutableListOf<String>()
    return TextChunker(chunkSize).split(text).map { chunk ->
        val reopen = if (wrapped) activeWrappers.joinToString("") { "<$it>" } else ""
        if (wrapped) Regex("</?([a-z][a-z0-9_-]{0,24})>", RegexOption.IGNORE_CASE).findAll(chunk.text).forEach { tag ->
            val name = tag.groupValues[1].lowercase()
            if (tag.value.startsWith("</")) {
                require(activeWrappers.lastOrNull() == name) { "语音范围标签未正确闭合。" }
                activeWrappers.removeAt(activeWrappers.lastIndex)
            } else {
                require(activeWrappers.size < 4) { "语音范围标签嵌套过深。" }
                activeWrappers.add(name)
            }
        }
        val close = if (wrapped) activeWrappers.asReversed().joinToString("") { "</$it>" } else ""
        val part = initialStyle + reopen + chunk.text + close
        require(part.length + speechCuePrefix(setting, request).length <= caps.maxTextChars) {
            "单个语音标签或公式超过当前模型的单段限制，请缩短内容。"
        }
        chunk.copy(text = part, request = request.copy(text = part))
    }.also {
        require(activeWrappers.isEmpty()) { "语音范围标签未正确闭合。" }
    }
}
