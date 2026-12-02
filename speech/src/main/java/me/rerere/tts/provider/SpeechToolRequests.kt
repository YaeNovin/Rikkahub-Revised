package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.TTSRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.roundToInt

/** Request bodies are shared with JVM wire-contract tests. No credentials belong here. */
fun buildOpenAiSpeechRequest(setting: TTSProviderSetting.OpenAI, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    return buildJsonObject {
        require(setting.responseFormat in listOf("mp3", "opus", "aac", "flac", "wav", "pcm")) { "不支持的 OpenAI 音频格式。" }
        put("model", setting.model.trim()); put("input", request.text)
        if (setting.voice.trim().startsWith("voice_")) putJsonObject("voice") { put("id", setting.voice.trim()) }
        else put("voice", setting.voice.trim())
        put("response_format", setting.responseFormat)
        request.delivery?.let { put("instructions", it) }; request.speed?.let { put("speed", it) }
    }
}

fun buildGeminiSpeechRequest(setting: TTSProviderSetting.Gemini, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    val caps = setting.speechToolCapabilities()
    val transcript = if (caps.delivery == SpeechDelivery.GEMINI_PROMPT && request.delivery != null) {
        // Legacy TTS models use prompt-based control. 3.8 treats text as verbatim,
        // so its direction must instead be attached as structured metadata.
        "Read the following transcript exactly. Performance directions: ${request.delivery}\n\nTranscript:\n${request.text}"
    } else request.text
    return buildJsonObject {
        putJsonArray("contents") { add(buildJsonObject {
            put("role", "user")
            putJsonArray("parts") { add(buildJsonObject {
                put("text", transcript)
                if (caps.delivery == SpeechDelivery.GEMINI_METADATA && request.delivery != null) {
                    putJsonObject("speech_metadata") { put("style", request.delivery) }
                }
            }) }
        }) }
        putJsonObject("generationConfig") {
            putJsonArray("responseModalities") { add("AUDIO") }
            if (caps.delivery == SpeechDelivery.GEMINI_METADATA) putJsonObject("responseFormat") {
                // Non-streaming 3.8 defaults to WAV; request raw PCM for the existing audio pipeline.
                putJsonObject("audio") { put("mimeType", "AUDIO_L16") }
            }
            putJsonObject("speechConfig") { putJsonObject("voiceConfig") {
                if (caps.delivery == SpeechDelivery.GEMINI_METADATA) put("voice", setting.voiceName)
                else putJsonObject("prebuiltVoiceConfig") { put("voiceName", setting.voiceName) }
            } }
        }
    }
}

fun buildQwenSpeechRequest(setting: TTSProviderSetting.Qwen, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    return buildJsonObject {
        put("model", setting.model)
        putJsonObject("input") {
            put("text", request.text); put("voice", setting.voice)
            if (setting.speechToolCapabilities().delivery == SpeechDelivery.QWEN_INSTRUCTION) {
                put("format", "pcm"); put("sample_rate", 24000)
                request.delivery?.let { put("instruction", it) }
                request.speed?.let { put("rate", it) }
                request.pitch?.let { put("pitch", Math.pow(2.0, it / 12.0)) }
                request.volume?.let { put("volume", (it * 50).roundToInt()) }
                val hint = setting.languageHint.trim()
                if (hint.isNotEmpty()) {
                    require(hint.matches(Regex("[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*"))) { "朗读语言提示需要为语言代码，例如 en、zh。" }
                    putJsonArray("language_hints") { add(hint) }
                }
            } else put("language_type", setting.languageType)
        }
    }
}

fun qwenSpeechUrl(setting: TTSProviderSetting.Qwen): String {
    val legacy = "/services/aigc/multimodal-generation/generation"
    val modern = "/services/audio/tts/SpeechSynthesizer"
    val suffix = if (setting.speechToolCapabilities().delivery == SpeechDelivery.QWEN_INSTRUCTION)
        modern else legacy
    val base = setting.baseUrl.trim().trimEnd('/').removeSuffix(legacy).removeSuffix(modern)
    return base + suffix
}

data class SystemSpeechParameters(val speechRate: Float, val pitchRatio: Float)

fun buildSystemSpeechParameters(setting: TTSProviderSetting.SystemTTS, input: TTSRequest): SystemSpeechParameters {
    val request = setting.resolveSpeechRequest(input).request
    return SystemSpeechParameters(request.speed ?: setting.speechRate,
        request.pitch?.let { Math.pow(2.0, it / 12.0).toFloat() } ?: setting.pitch)
}

internal fun speechCuePrefix(setting: TTSProviderSetting, request: TTSRequest): String =
    if (setting.speechToolCapabilities().delivery == SpeechDelivery.SQUARE_CUE && request.delivery != null) {
        "[${request.delivery.replace('[', '(').replace(']', ')').replace('\n', ' ')}] "
    } else ""

private fun encodedSpeechText(setting: TTSProviderSetting, request: TTSRequest): String {
    val text = speechCuePrefix(setting, request) + request.text
    require(text.length <= setting.speechToolCapabilities().maxTextChars) { "单段语音文字超过该模型限制。" }
    return text
}

fun buildElevenLabsSpeechRequest(setting: TTSProviderSetting.ElevenLabs, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    val caps = setting.speechToolCapabilities()
    val known = caps.recognized
    val style = if (caps.styleRange != null) request.style ?: setting.style else null
    style?.let { require(it.isFinite() && it in 0f..1f) { "风格强度需要为 0–1。" } }
    val boost = if (caps.speakerBoostSupported) request.speakerBoost ?: setting.speakerBoost else null
    return buildJsonObject {
        put("text", encodedSpeechText(setting, request)); put("model_id", setting.model)
        if (known || style != null || boost != null) putJsonObject("voice_settings") {
            if (known) { put("stability", setting.stability); put("similarity_boost", setting.similarityBoost) }
            request.speed?.let { put("speed", it) }
            style?.let { put("style", it) }
            boost?.let { put("use_speaker_boost", it) }
        }
    }
}

fun elevenLabsSpeechUrl(setting: TTSProviderSetting.ElevenLabs): String =
    speechEndpoint(setting.baseUrl, "/v1/text-to-speech").toHttpUrl().newBuilder()
        .addPathSegment(setting.voiceId.trim()).addQueryParameter("output_format", "mp3_44100_128").build().toString()

fun buildFishSpeechRequest(setting: TTSProviderSetting.FishAudio, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    return buildJsonObject {
        put("text", encodedSpeechText(setting, request))
        if (setting.referenceId.isNotBlank()) put("reference_id", setting.referenceId)
        put("format", setting.format)
        if (setting.speechToolCapabilities().recognized) {
            put("temperature", setting.temperature); put("top_p", setting.topP)
            putJsonObject("prosody") { put("speed", request.speed ?: setting.speed) }
            put("chunk_length", setting.chunkLength); put("normalize", setting.normalize); put("latency", setting.latency)
        }
    }
}

fun buildGroqSpeechRequest(setting: TTSProviderSetting.Groq, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    return buildJsonObject {
        put("model", setting.model); put("input", encodedSpeechText(setting, request))
        put("voice", setting.voice); put("response_format", "wav")
    }
}

fun buildStepSpeechRequest(setting: TTSProviderSetting.Step, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    val caps = setting.speechToolCapabilities()
    return buildJsonObject {
        put("model", setting.model); put("input", request.text); put("voice", setting.voice)
        put("response_format", setting.responseFormat)
        if (caps.recognized) {
            put("speed", request.speed ?: setting.speed); put("volume", request.volume ?: setting.volume); put("sample_rate", setting.sampleRate)
            val normalization = request.normalization ?: setting.textNormalization
            require(normalization in listOf("standard", "enhanced")) { "不支持的 Step 文本归一化方式。" }
            if (normalization != "standard" || request.normalization != null) put("text_normalization", normalization)
            if (caps.delivery == SpeechDelivery.STEP_INSTRUCTION) {
                (request.delivery ?: setting.instruction.takeIf(String::isNotBlank))?.let {
                    require(it.length <= caps.maxDeliveryChars) { "Step 语音指导超过当前模型长度限制。" }
                    put("instruction", it)
                }
            }
        }
    }
}

fun buildXaiSpeechRequest(setting: TTSProviderSetting.XAI, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    require(setting.format in listOf("mp3", "wav", "pcm")) { "当前播放器不支持所选 xAI 音频格式。" }
    require(setting.sampleRate in listOf(8000, 16000, 22050, 24000, 44100, 48000)) { "无效的 xAI 采样率。" }
    return buildJsonObject {
        put("text", request.text); put("voice_id", setting.voiceId); put("language", setting.language)
        request.speed?.let { put("speed", it) }
        if (setting.format != "mp3" || setting.sampleRate != 24000) putJsonObject("output_format") {
            put("codec", setting.format); put("sample_rate", setting.sampleRate)
        }
        val normalize = request.normalization?.let { it == "on" } ?: setting.textNormalization
        if (normalize || request.normalization != null) put("text_normalization", normalize)
    }
}

fun buildMiniMaxSpeechRequest(setting: TTSProviderSetting.MiniMax, input: TTSRequest): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    return buildMiniMaxSpeechRequest(setting.copy(speed = request.speed ?: setting.speed,
        emotion = request.emotion ?: setting.emotion, pitch = request.pitch ?: setting.pitch,
        volume = request.volume ?: setting.volume, textNormalizationMode = request.normalization ?: setting.textNormalizationMode), request.text)
}

fun buildMiMoSpeechRequest(setting: TTSProviderSetting.MiMo, input: TTSRequest, referenceAudio: String? = null): JsonObject {
    val request = setting.resolveSpeechRequest(input).request
    return buildMiMoSpeechRequest(setting.copy(styleInstruction = request.delivery ?: setting.styleInstruction), request.text, referenceAudio)
}
