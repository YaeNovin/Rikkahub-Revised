package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.AudioFormat
import org.junit.Assert.*
import org.junit.Test

class GeminiSpeechDecoderTest {
    private val setting = TTSProviderSetting.Gemini(model = "gemini-3.8-flash-tts")
    private fun body(mime: String, data: String = "AQID") = buildJsonObject {
        putJsonArray("candidates") { add(buildJsonObject { putJsonObject("content") { putJsonArray("parts") {
            add(buildJsonObject { put("text", "ignored non-audio part") })
            add(buildJsonObject { putJsonObject("inlineData") { put("mimeType", mime); put("data", data) } })
        } } }) }
    }.toString()

    @Test fun wavContainersAreNotPassedToTheRawPcmDecoder() {
        val audio = decodeGeminiSpeechResponse(setting, body("audio/wav")).single()
        assertEquals(AudioFormat.WAV, audio.format)
        assertNull(audio.sampleRate)
        assertTrue(audio.isLast)
        assertArrayEquals(byteArrayOf(1, 2, 3), audio.data)
    }
    @Test fun legacyRawPcmStillUsesTheReturnedRateAndChannels() {
        val audio = decodeGeminiSpeechResponse(setting, body("audio/L16;codec=pcm;rate=24000;channels=1")).single()
        assertEquals(AudioFormat.PCM, audio.format)
        assertEquals(24000, audio.sampleRate)
        assertEquals("16", audio.metadata["bitDepth"])
    }
    @Test(expected = IllegalStateException::class) fun safetyOrEmptyResponseCannotBeReportedAsAudio() {
        decodeGeminiSpeechResponse(setting, """{"candidates":[{"finishReason":"SAFETY"}]}""")
    }
    @Test(expected = IllegalStateException::class) fun unknownFormatsDoNotSilentlyBecomePcm() {
        decodeGeminiSpeechResponse(setting, body("application/json"))
    }
    @Test(expected = IllegalStateException::class) fun emptyAudioIsRejected() {
        decodeGeminiSpeechResponse(setting, body("audio/L16", ""))
    }
    @Test(expected = IllegalStateException::class) fun invalidBase64IsRejected() {
        decodeGeminiSpeechResponse(setting, body("audio/L16", "invalid!"))
    }
    @Test(expected = IllegalStateException::class) fun truncatedGenerationIsNotReportedAsFinishedSpeech() {
        val root = Json.parseToJsonElement(body("audio/L16")).jsonObject
        val candidate = root.getValue("candidates").jsonArray.single().jsonObject
        val interrupted = JsonObject(root + ("candidates" to JsonArray(listOf(JsonObject(candidate + ("finishReason" to JsonPrimitive("MAX_TOKENS")))))))
        decodeGeminiSpeechResponse(setting, interrupted.toString())
    }
}
