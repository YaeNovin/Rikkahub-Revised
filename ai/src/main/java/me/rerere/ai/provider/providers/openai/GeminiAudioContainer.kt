package me.rerere.ai.provider.providers.openai

/** Container signatures, not a claim that the complete stream has decoded successfully. */
internal fun matchesGeminiAudioContainer(bytes: ByteArray, format: String): Boolean {
    fun text(offset: Int, value: String) = bytes.size >= offset + value.length &&
        value.indices.all { bytes[offset + it] == value[it].code.toByte() }
    fun byte(index: Int) = bytes.getOrNull(index)?.toInt()?.and(255) ?: -1
    return when (format) {
        "wav" -> text(0, "RIFF") && text(8, "WAVE")
        "aiff" -> text(0, "FORM") && (text(8, "AIFF") || text(8, "AIFC"))
        "mp3" -> text(0, "ID3") || (byte(0) == 255 && byte(1) and 224 == 224 && byte(1) and 6 != 0)
        "aac" -> byte(0) == 255 && byte(1) and 246 == 240
        "ogg", "opus" -> text(0, "OggS")
        "flac" -> text(0, "fLaC")
        "m4a" -> text(4, "ftyp")
        "webm" -> listOf(0x1a, 0x45, 0xdf, 0xa3).indices.all { byte(it) == listOf(0x1a, 0x45, 0xdf, 0xa3)[it] }
        else -> false
    }
}
