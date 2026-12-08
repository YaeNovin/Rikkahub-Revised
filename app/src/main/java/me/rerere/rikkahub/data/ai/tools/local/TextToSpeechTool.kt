package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getSelectedTTSProvider
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.controller.splitSpeechRequest
import me.rerere.tts.provider.*

internal fun buildTextToSpeechTool(
    eventBus: AppEventBus,
    settingsStore: SettingsStore,
): Tool = createTextToSpeechTool(
    provider = settingsStore.settingsFlow.value.getSelectedTTSProvider(),
    currentProvider = { settingsStore.settingsFlow.value.getSelectedTTSProvider() },
    onSpeak = { request, provider -> eventBus.emit(AppEvent.Speak(request.text, request, provider.id, provider.speechToolCapabilities().model)) },
)

/** Bind the schema, JSON guidance and execution to one settings snapshot. */
internal fun createTextToSpeechTool(
    provider: TTSProviderSetting?,
    currentProvider: () -> TTSProviderSetting?,
    onSpeak: suspend (TTSRequest, TTSProviderSetting) -> Unit,
): Tool = Tool(
    name = "text_to_speech",
    description = """
        Speak text aloud to the user using their configured text-to-speech service.
        Use this when the user asks you to read something aloud, or when audio output is appropriate.
        The tool returns when the playback request is queued, not when synthesis or playback succeeds.
        Only text is required. Omit optional parameters to keep the user's configuration.
        The JSON contract below describes the current speech model and native markup; arguments are defined in this tool's parameter schema.
        Do not select or change the user's speech model, voice, provider, credentials or endpoint.
    """.trimIndent().replace("\n", " ") + "\n" + speechContract(provider, includeParameters = false),
    // Usage discovery only. Generation must not append this contract to system instructions.
    systemPrompt = { _, _ ->
        speechContract(provider, includeParameters = true)
    },
    parameters = {
        InputSchema.Obj(
            properties = (provider?.speechToolCapabilities() ?: SpeechToolCapabilities("none", "", false)).parameterProperties(),
            required = SPEECH_TOOL_REQUIRED_PARAMETERS
        )
    },
    execute = {
        val selected = requireNotNull(provider) { "No TTS provider selected" }
        require(currentProvider() == selected) { "语音配置已更改，请按当前配置重新发起请求。" }
        val input = it as? JsonObject ?: error("Speech arguments must be a JSON object")
        fun string(name: String): String? {
            val value = input[name]?.takeUnless { it is JsonNull } ?: return null
            require(value is JsonPrimitive && value.isString) { "$name must be a string" }
            return value.content
        }
        fun number(name: String): JsonPrimitive? {
            val value = input[name]?.takeUnless { it is JsonNull } ?: return null
            require(value is JsonPrimitive && !value.isString && value.floatOrNull != null) { "$name must be a number" }
            return value
        }
        fun boolean(name: String): Boolean? {
            val value = input[name]?.takeUnless { it is JsonNull } ?: return null
            require(value is JsonPrimitive && !value.isString && value.booleanOrNull != null) { "$name must be a boolean" }
            return value.booleanOrNull
        }
        val format = when (string("text_format")) {
            null, "plain" -> SpeechTextFormat.PLAIN
            "provider_markup" -> SpeechTextFormat.PROVIDER_MARKUP
            else -> error("text_format must be plain or provider_markup")
        }
        val pitchValue = number("pitch")
        require(pitchValue == null || pitchValue.intOrNull != null) { "pitch must be an integer" }
        val resolved = selected.resolveSpeechRequest(TTSRequest(
            text = string("text") ?: error("text is required"), delivery = string("delivery"), emotion = string("emotion"),
            speed = number("speed")?.floatOrNull, pitch = pitchValue?.intOrNull, textFormat = format,
            volume = number("volume")?.floatOrNull, normalization = string("normalization"),
            style = number("style")?.floatOrNull, speakerBoost = boolean("speaker_boost"),
        ))
        val knownKeys = setOf("text", "delivery", "emotion", "speed", "pitch", "text_format", "volume", "normalization", "style", "speaker_boost")
        val fallbacks = resolved.fallbacks + if (input.keys.any { it !in knownKeys }) listOf("unknown_parameters_omitted") else emptyList()
        splitSpeechRequest(selected, resolved.request) // Validate all chunks before queueing any request.
        onSpeak(resolved.request, selected)
        val payload = buildJsonObject {
            put("success", true)
            put("status", "queued")
            put("provider", selected.speechToolCapabilities().provider)
            put("provider_id", selected.id.toString())
            put("model", selected.speechToolCapabilities().model)
            put("fallbacks", JsonArray(fallbacks.map(::JsonPrimitive)))
            put("playback_confirmed", false)
        }
        listOf(UIMessagePart.Text(payload.toString()))
    }
)

private fun speechContract(provider: TTSProviderSetting?, includeParameters: Boolean): String =
    provider?.speechToolGuidance(includeParameters) ?: buildJsonObject {
        put("contract_version", SPEECH_TOOL_CONTRACT_VERSION); put("tool", "text_to_speech"); put("enabled", false)
        put("reason", "No speech provider selected; do not call this tool.")
    }.toString()
