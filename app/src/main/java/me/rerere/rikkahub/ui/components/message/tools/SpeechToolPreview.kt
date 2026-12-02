package me.rerere.rikkahub.ui.components.message.tools

import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.removeSpeechControlMarkup
import kotlin.uuid.Uuid

private val speechReplayJson = Json { ignoreUnknownKeys = true }

internal fun speechToolRequest(arguments: JsonElement): TTSRequest? = runCatching {
    speechReplayJson.decodeFromJsonElement(TTSRequest.serializer(), arguments)
}.getOrNull()

internal fun speechToolPreviewText(arguments: JsonElement): String {
    val request = speechToolRequest(arguments) ?: return ""
    return if (request.textFormat == SpeechTextFormat.PROVIDER_MARKUP) removeSpeechControlMarkup(request.text) else request.text
}

internal fun speechToolReplayEvent(arguments: JsonElement, result: JsonElement?): AppEvent.Speak? {
    val request = speechToolRequest(arguments) ?: return null
    val output = result as? JsonObject
    val providerId = output?.get("provider_id")?.let { value ->
        val id = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
        runCatching { Uuid.parse(id) }.getOrNull() ?: return null
    }
    val model = output?.get("model")?.let { value ->
        (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
    }
    return AppEvent.Speak(request.text, request, providerId, model)
}
