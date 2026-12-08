package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest

/** This is the app's contract, not a bag of parameters forwarded to every vendor. */
enum class SpeechDelivery { NONE, INSTRUCTIONS, MIMO_USER, GEMINI_PROMPT, GEMINI_METADATA, STEP_INSTRUCTION, QWEN_INSTRUCTION, SQUARE_CUE }
enum class SpeechMarkup { NONE, MIMO, MINIMAX, MINIMAX_PAUSE, SQUARE, FISH_S1, STEP, XAI, GEMINI_EVENTS, ELEVEN_BREAK }

const val SPEECH_TOOL_CONTRACT_VERSION = 2
val SPEECH_TOOL_REQUIRED_PARAMETERS = listOf("text")

data class SpeechToolCapabilities(
    val provider: String,
    val model: String,
    val recognized: Boolean,
    val delivery: SpeechDelivery = SpeechDelivery.NONE,
    val markup: SpeechMarkup = SpeechMarkup.NONE,
    val speedRange: ClosedFloatingPointRange<Float>? = null,
    val pitchRange: IntRange? = null,
    val emotions: List<String> = emptyList(),
    val maxDeliveryChars: Int = 1200,
    val maxTextChars: Int = 4096,
    val singing: Boolean = false,
    val protocolCompatible: Boolean = true,
    val modelMetadata: SpeechModelMetadata? = null,
    val unavailableReason: String? = null,
    val volumeRange: ClosedFloatingPointRange<Float>? = null,
    val normalizationModes: List<String> = emptyList(),
    val styleRange: ClosedFloatingPointRange<Float>? = null,
    val speakerBoostSupported: Boolean = false,
) {
    val optionalParameters: List<String> get() = buildList {
        if (delivery != SpeechDelivery.NONE) add("delivery")
        if (emotions.isNotEmpty()) add("emotion")
        if (speedRange != null) add("speed")
        if (pitchRange != null) add("pitch")
        if (volumeRange != null) add("volume")
        if (normalizationModes.isNotEmpty()) add("normalization")
        if (styleRange != null) add("style")
        if (speakerBoostSupported) add("speaker_boost")
        add("text_format")
    }

    fun parameterProperties(): JsonObject = buildJsonObject {
        putJsonObject("text") {
            put("type", "string"); put("minLength", 1); put("maxLength", 32_768)
            put("description", "Required. Words to speak, without Markdown. Long text is split by the app. Do not put performance directions here unless text_format=provider_markup.")
        }
        if (delivery != SpeechDelivery.NONE) putJsonObject("delivery") {
            put("type", "string"); put("maxLength", maxDeliveryChars)
            put("description", "Optional free-form performance directions for this call, not a fixed emotion vocabulary. Examples are illustrative, not exhaustive. Omit to keep the user's configured style. Does not change the voice or model.")
            val examples = expressionProfile().deliveryExamples
            if (examples.isNotEmpty()) put("examples", JsonArray(examples.map(::JsonPrimitive)))
        }
        if (emotions.isNotEmpty()) putJsonObject("emotion") {
            put("type", "string"); put("enum", JsonArray(emotions.map(::JsonPrimitive)))
            put("description", "Optional. A documented emotion for the current speech model; omit to keep the configured or automatic emotion.")
        }
        speedRange?.let { range -> putJsonObject("speed") {
            put("type", "number"); put("minimum", range.start); put("maximum", range.endInclusive)
            put("description", "Optional synthesis speed multiplier, 1.0=normal. Omit to keep the user's setting. This is not playback speed.")
        } }
        pitchRange?.let { range -> putJsonObject("pitch") {
            put("type", "integer"); put("minimum", range.first); put("maximum", range.last)
            put("description", "Optional pitch in semitones; 0=normal. Omit to keep the user's setting.")
        } }
        volumeRange?.let { range -> putJsonObject("volume") {
            put("type", "number"); put("minimum", range.start); put("maximum", range.endInclusive)
            put("description", "Optional synthesis volume multiplier; 1.0 is normal. This is not the device volume.")
        } }
        if (normalizationModes.isNotEmpty()) putJsonObject("normalization") {
            put("type", "string"); put("enum", JsonArray(normalizationModes.map(::JsonPrimitive)))
            put("description", "Optional text normalization for numbers, units and symbols. Omit to keep the user's setting. Values are specific to the current service and model.")
        }
        styleRange?.let { range -> putJsonObject("style") {
            put("type", "number"); put("minimum", range.start); put("maximum", range.endInclusive)
            put("description", "Optional ElevenLabs numeric style exaggeration, confirmed by this service's model API. It is not a natural-language emotion or delivery instruction.")
        } }
        if (speakerBoostSupported) putJsonObject("speaker_boost") {
            put("type", "boolean"); put("description", "Optional ElevenLabs speaker similarity boost, confirmed by the model API. May increase synthesis latency.")
        }
        putJsonObject("text_format") {
            val formats = if (markup == SpeechMarkup.NONE) listOf("plain") else listOf("plain", "provider_markup")
            put("type", "string"); put("enum", JsonArray(formats.map(::JsonPrimitive)))
            put("default", "plain")
            put("description", "Optional, default plain. Use provider_markup only for intentional voice control tags, never for ordinary parentheses, citations or equations. Unsupported control markup is removed and reported.")
        }
    }

    fun parameterSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", parameterProperties())
        put("required", JsonArray(SPEECH_TOOL_REQUIRED_PARAMETERS.map(::JsonPrimitive)))
    }

    fun manifest(includeParameters: Boolean = true): JsonObject = buildJsonObject {
        val profile = expressionProfile()
        put("contract_version", SPEECH_TOOL_CONTRACT_VERSION); put("tool", "text_to_speech")
        put("snapshot_scope", "current_request")
        put("enabled", protocolCompatible); put("provider", provider); put("model", model)
        unavailableReason?.let { put("disabled_reason", it) }
        put("model_recognized", recognized); put("model_selected_by_user", true)
        if (includeParameters) {
            put("required_parameters", JsonArray(SPEECH_TOOL_REQUIRED_PARAMETERS.map(::JsonPrimitive)))
            put("optional_parameters", JsonArray(optionalParameters.map(::JsonPrimitive)))
            put("parameters", parameterSchema())
        }
        putJsonObject("expression") {
            put("delivery_mode", if (delivery == SpeechDelivery.NONE) "unsupported" else "free_text")
            put("delivery_transport", delivery.name.lowercase())
            put("emotion_mode", if (emotions.isEmpty()) "unsupported" else "documented_enum")
            if (emotions.isNotEmpty()) put("emotion_source", "bundled_official_schema_for_current_model")
            put("markup", markup.name.lowercase()); put("singing", singing)
            put("tag_examples", JsonArray(tagExamples().map(::JsonPrimitive)))
            put("examples_are_exhaustive", false)
            put("custom_inline_descriptions", profile.customTags)
            put("custom_descriptions", delivery != SpeechDelivery.NONE || profile.customTags)
            put("scope", "Speech tool arguments only; never put control tags in the visible chat reply.")
            if (markup == SpeechMarkup.MIMO) put("long_text", "Use delivery for persistent directions. An initial parenthesized direction in provider_markup is repeated for each chunk; square events are used only at their original position.")
        }
        putJsonObject("capability_sources") {
            put("expression", if (!recognized || !SpeechExpressionCatalog.available) "conservative_fallback" else "bundled_official_documentation")
            SpeechExpressionCatalog.reviewed?.let { put("documentation_reviewed", it) }
            if (profile.references.isNotEmpty()) put("references", JsonArray(profile.references.map(::JsonPrimitive)))
            put("expression_vocabulary_api", "not_exposed")
            put("model_metadata_api", if (provider == "elevenlabs") "available_via_get_models" else "no_documented_expression_metadata")
            put("metadata_status", if (modelMetadata == null) "not_available_or_expired" else "cached")
            put("delivery_length_limit", if (delivery in listOf(SpeechDelivery.STEP_INSTRUCTION, SpeechDelivery.INSTRUCTIONS)) "official_model_documentation" else "application_safety_limit")
        }
        modelMetadata?.let { put("provider_model_metadata", it.manifest()) }
        putJsonObject("limits") {
            put("per_request_text_chars", maxTextChars); put("long_text", "split_by_app")
            put("role", "Effective application limits, combined with known provider constraints; may be lower than the provider maximum.")
        }
        putJsonObject("policy") {
            put("when_to_call", "When the user requests audible output or the conversation explicitly calls for it.")
            put("wording", "Preserve the words to speak; do not add fillers, laughter or singing unless requested or appropriate to an explicitly expressive task.")
            put("unsupported_optional_parameters", "Omit and report in fallbacks; preserve the selected provider and model.")
            put("unknown_model", "Basic speech plus fields explicitly confirmed by the provider model API; never infer advanced expression syntax.")
            put("invalid_arguments", "Reject invalid types or out-of-range values; do not silently alter them.")
            put("result", "queued means requested, not synthesized or played successfully.")
            put("network_failure", "Report failure. No automatic provider switch or billed retry.")
        }
    }

    fun tagExamples(): List<String> = expressionProfile().let { it.tagExamples + if (singing) it.singingExamples else emptyList() }
}

private fun String.isSnapshotOf(base: String): Boolean = this == base ||
    (startsWith("$base-") && removePrefix("$base-").matches(Regex("\\d{4}-\\d{2}-\\d{2}")))

/** Match the route's model, not the provider's display name. Never rewrite a routing ID. */
fun TTSProviderSetting.speechToolCapabilities(): SpeechToolCapabilities {
    val original = when (this) {
        is TTSProviderSetting.OpenAI -> model; is TTSProviderSetting.Gemini -> model
        is TTSProviderSetting.MiniMax -> model; is TTSProviderSetting.MiMo -> model
        is TTSProviderSetting.Step -> model; is TTSProviderSetting.Qwen -> model
        is TTSProviderSetting.Groq -> model; is TTSProviderSetting.ElevenLabs -> model
        is TTSProviderSetting.FishAudio -> model
        is TTSProviderSetting.SystemTTS -> "android-system-tts"
        is TTSProviderSetting.XAI -> "service-default"
    }.trim()
    val id = original.substringAfterLast('/').lowercase()
    fun caps(provider: String, known: Boolean, delivery: SpeechDelivery = SpeechDelivery.NONE,
             markup: SpeechMarkup = SpeechMarkup.NONE, speed: ClosedFloatingPointRange<Float>? = null,
             pitch: IntRange? = null, emotions: List<String> = emptyList(), deliveryLimit: Int = 1200,
             textLimit: Int = 4096, singing: Boolean = false, compatible: Boolean = true) = SpeechToolCapabilities(
        provider, original, known, delivery, markup, speed, pitch, emotions, deliveryLimit, textLimit, singing, compatible)
    val base = when (this) {
        is TTSProviderSetting.OpenAI -> {
            val expressive = id.isSnapshotOf("gpt-4o-mini-tts")
            val known = expressive || id in listOf("tts-1", "tts-1-hd", "tts-1-1106", "tts-1-hd-1106")
            caps("openai", known, if (expressive) SpeechDelivery.INSTRUCTIONS else SpeechDelivery.NONE,
                speed = if (known) 0.25f..4f else null, deliveryLimit = 4096, compatible = !id.contains("realtime"))
        }
        is TTSProviderSetting.Gemini -> {
            val metadata = id in listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts")
            val legacy = id in listOf("gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts", "gemini-3.1-flash-tts-preview")
            caps("google", metadata || legacy, when { metadata -> SpeechDelivery.GEMINI_METADATA; legacy -> SpeechDelivery.GEMINI_PROMPT; else -> SpeechDelivery.NONE },
                if (metadata) SpeechMarkup.GEMINI_EVENTS else SpeechMarkup.NONE)
        }
        is TTSProviderSetting.MiniMax -> {
            val known = capabilities().recognized
            caps("minimax", known, markup = when { !known -> SpeechMarkup.NONE; id.startsWith("speech-2.8-") -> SpeechMarkup.MINIMAX; else -> SpeechMarkup.MINIMAX_PAUSE },
                speed = if (known) 0.5f..2f else null, pitch = if (known) -12..12 else null, emotions = capabilities().emotions, textLimit = 9999).copy(
                    volumeRange = if (known) 0.01f..10f else null,
                    normalizationModes = if (!known) emptyList() else listOf("off", "basic") + if (supportsQualityNormalization()) listOf("quality") else emptyList())
        }
        is TTSProviderSetting.MiMo -> {
            val known = capabilities().recognized
            caps("mimo", known, if (known) SpeechDelivery.MIMO_USER else SpeechDelivery.NONE,
                if (known) SpeechMarkup.MIMO else SpeechMarkup.NONE,
                singing = id in listOf("mimo-v2.5-tts", "mimo-v2-tts"))
        }
        is TTSProviderSetting.Step -> {
            val expressive = id in listOf("stepaudio-2.5-tts", "stepaudio-3-tts")
            val known = expressive || id in listOf("step-tts-mini", "step-tts-vivid", "step-tts-2")
            caps("step", known, if (expressive) SpeechDelivery.STEP_INSTRUCTION else SpeechDelivery.NONE,
                if (expressive) SpeechMarkup.STEP else SpeechMarkup.NONE, if (known) 0.5f..2f else null,
                deliveryLimit = if (id == "stepaudio-3-tts") 500 else 200, textLimit = 1000).copy(
                    volumeRange = if (known) 0.1f..2f else null,
                    normalizationModes = if (known) listOf("standard", "enhanced") else emptyList())
        }
        is TTSProviderSetting.Qwen -> {
            val modern = listOf("qwen-audio-3.0-tts-flash", "qwen-audio-3.0-tts-plus", "qwen-audio-3.1-tts-flash", "qwen-audio-3.1-tts-plus").any(id::isSnapshotOf)
            val known = modern || listOf("qwen3-tts-flash", "qwen-tts").any(id::isSnapshotOf)
            caps("qwen", known, if (modern) SpeechDelivery.QWEN_INSTRUCTION else SpeechDelivery.NONE,
                if (modern) SpeechMarkup.SQUARE else SpeechMarkup.NONE, if (modern) 0.5f..2f else null,
                if (modern) -12..12 else null, deliveryLimit = 1200, textLimit = 600, compatible = !id.contains("realtime"))
                .copy(volumeRange = if (modern) 0f..2f else null)
        }
        is TTSProviderSetting.ElevenLabs -> {
            val expressive = id in listOf("eleven_v3", "eleven_v4")
            val known = expressive || id in listOf("eleven_multilingual_v2", "eleven_flash_v2_5", "eleven_turbo_v2_5", "eleven_turbo_v2", "eleven_monolingual_v1", "eleven_multilingual_v1")
            caps("elevenlabs", known, if (expressive) SpeechDelivery.SQUARE_CUE else SpeechDelivery.NONE,
                when { expressive -> SpeechMarkup.SQUARE; known -> SpeechMarkup.ELEVEN_BREAK; else -> SpeechMarkup.NONE },
                if (known) 0.7f..1.2f else null, deliveryLimit = 160)
        }
        is TTSProviderSetting.FishAudio -> {
            val modern = id in listOf("s2.1-pro", "s2.1-pro-free", "s2-pro")
            val known = modern || id == "s1"
            caps("fish", known, if (modern) SpeechDelivery.SQUARE_CUE else SpeechDelivery.NONE,
                when { modern -> SpeechMarkup.SQUARE; id == "s1" -> SpeechMarkup.FISH_S1; else -> SpeechMarkup.NONE },
                if (known) 0.5f..2f else null, deliveryLimit = 160)
        }
        is TTSProviderSetting.Groq -> {
            val english = id == "orpheus-v1-english"
            caps("groq", english || id == "orpheus-arabic-saudi", if (english) SpeechDelivery.SQUARE_CUE else SpeechDelivery.NONE,
                if (english) SpeechMarkup.SQUARE else SpeechMarkup.NONE, deliveryLimit = 60, textLimit = 200)
        }
        is TTSProviderSetting.XAI -> caps("xai", true, markup = SpeechMarkup.XAI, speed = 0.7f..1.5f, textLimit = 15_000, singing = true)
            .copy(normalizationModes = listOf("off", "on"))
        is TTSProviderSetting.SystemTTS -> caps("android", true, speed = 0.5f..2f, pitch = -12..12)
    }
    val metadata = (this as? TTSProviderSetting.ElevenLabs)?.currentModelMetadata() ?: return base
    return base.copy(
        maxTextChars = minOf(base.maxTextChars, metadata.maximumTextLength ?: base.maxTextChars),
        protocolCompatible = base.protocolCompatible && metadata.canDoTextToSpeech != false,
        modelMetadata = metadata,
        unavailableReason = if (metadata.canDoTextToSpeech == false) "当前服务的模型接口明确报告此型号不支持语音合成。" else null,
        styleRange = if (metadata.canUseStyle == true) 0f..1f else null,
        speakerBoostSupported = metadata.canUseSpeakerBoost == true,
    )
}

data class ResolvedSpeechRequest(val request: TTSRequest, val fallbacks: List<String>)

fun TTSProviderSetting.resolveSpeechRequest(input: TTSRequest): ResolvedSpeechRequest {
    val caps = speechToolCapabilities()
    require(caps.protocolCompatible) { caps.unavailableReason ?: "所选语音模型需要另一种接口，请选择当前合成接口支持的型号。" }
    require(input.text.isNotBlank() && input.text.length <= 32_768) { "朗读文本需要为 1–32768 个字符。" }
    val fallbacks = mutableListOf<String>()
    fun unsupported(name: String) { fallbacks.add("${name}_unsupported") }
    val delivery = input.delivery?.trim()?.takeIf(String::isNotBlank)?.let {
        require(it.length <= 4096) { "语音风格说明过长。" }
        if (caps.delivery == SpeechDelivery.NONE) { unsupported("delivery"); null }
        else { require(it.length <= caps.maxDeliveryChars) { "该模型的语音风格说明最多 ${caps.maxDeliveryChars} 个字符。" }; it }
    }
    val emotion = input.emotion?.trim()?.takeIf(String::isNotBlank)?.let {
        if (caps.emotions.isEmpty()) { unsupported("emotion"); null }
        else if (it !in caps.emotions) { fallbacks.add("emotion_not_supported_by_model"); null } else it
    }
    val speed = input.speed?.let {
        require(it.isFinite() && it > 0) { "语速必须为有限正数。" }
        val range = caps.speedRange
        if (range == null) { unsupported("speed"); null }
        else { require(it in range) { "该模型的语速范围为 ${range.start}–${range.endInclusive}。" }; it }
    }
    val pitch = input.pitch?.let {
        val range = caps.pitchRange
        if (range == null) { unsupported("pitch"); null }
        else { require(it in range) { "该模型的音调范围为 ${range.first}–${range.last} 半音。" }; it }
    }
    fun bounded(name: String, value: Float?, range: ClosedFloatingPointRange<Float>?): Float? = value?.let {
        require(it.isFinite()) { "$name 必须为有限数值。" }
        if (range == null) { unsupported(name); null }
        else { require(it in range) { "$name 超出当前模型支持范围。" }; it }
    }
    val volume = bounded("volume", input.volume, caps.volumeRange)
    val style = bounded("style", input.style, caps.styleRange)
    val speakerBoost = input.speakerBoost?.let {
        if (caps.speakerBoostSupported) it else { unsupported("speaker_boost"); null }
    }
    val normalization = input.normalization?.trim()?.takeIf(String::isNotBlank)?.let {
        when {
            it in caps.normalizationModes -> it
            this is TTSProviderSetting.MiniMax && caps.recognized && it == "quality" -> {
                fallbacks.add("normalization_quality_fell_back_to_basic"); "basic"
            }
            else -> { unsupported("normalization"); null }
        }
    }
    val removeMarkup = input.textFormat == SpeechTextFormat.PROVIDER_MARKUP && caps.markup == SpeechMarkup.NONE
    if (removeMarkup) fallbacks.add("inline_markup_removed")
    var text = if (removeMarkup) removeSpeechControlMarkup(input.text) else input.text
    if (input.textFormat == SpeechTextFormat.PROVIDER_MARKUP && caps.markup == SpeechMarkup.MINIMAX_PAUSE) {
        val cleaned = text.replace(Regex("\\((?:laughs|chuckle|coughs|clear-throat|groans|breath|pant|inhale|exhale|gasps|sniffs|sighs|snorts|burps|lip-smacking|humming|hissing|emm|sneezes)\\)"), "")
        if (cleaned != text) fallbacks.add("interjections_unsupported")
        text = cleaned
    }
    require(text.isNotBlank()) { "移除不支持的语音标签后没有可朗读文字。" }
    return ResolvedSpeechRequest(input.copy(text = text, delivery = delivery, emotion = emotion, speed = speed, pitch = pitch,
        volume = volume, style = style, speakerBoost = speakerBoost, normalization = normalization,
        textFormat = if (removeMarkup) SpeechTextFormat.PLAIN else input.textFormat), fallbacks)
}

/** Only called for explicitly marked provider markup. Plain parentheses/citations are untouched. */
fun removeSpeechControlMarkup(text: String): String = text
    .replace(Regex("""\[[^\]\n]{1,256}\]|\([^\)\n]{1,256}\)|（[^）\n]{1,256}）|<#\d+(?:\.\d+)?#>"""), "")
    .replace(Regex("""</?[A-Za-z][^<>\n]{0,256}>"""), "")
    .trim()

private val manifestJson = Json { prettyPrint = true }
fun TTSProviderSetting.speechToolGuidance(includeParameters: Boolean = true): String {
    val contract = speechToolCapabilities().manifest(includeParameters)
    return if (includeParameters) manifestJson.encodeToString(JsonObject.serializer(), contract) else contract.toString()
}

fun SpeechToolCapabilities.userSummary(): String {
    if (!protocolCompatible) return unavailableReason ?: "当前模型 $model 需要其他语音接口，请更换为当前服务支持的语音合成型号。"
    val labels = mapOf("delivery" to "风格指导", "emotion" to "情绪", "speed" to "合成语速", "pitch" to "音调", "volume" to "合成音量",
        "normalization" to "文本归一化", "style" to "风格强度", "speaker_boost" to "音色增强")
    val options = optionalParameters.mapNotNull(labels::get)
    return "当前语音模型：$model。" + if (!recognized) "未核实此型号的表达语法，使用基础朗读及接口明确支持的参数。" +
        (if (options.isEmpty()) "" else "可选：${options.joinToString("、")}。")
        else "仅朗读文字必填" + (if (options.isEmpty()) "。" else "，可选：${options.joinToString("、")}。") +
            (if (delivery != SpeechDelivery.NONE) "风格指导可自由描述，不限于示例。" else "") +
            (if (markup != SpeechMarkup.NONE) "支持该型号专用的语音标记。" else "") +
            (if (modelMetadata != null) "已结合当前服务返回的模型能力。" else "")
}
