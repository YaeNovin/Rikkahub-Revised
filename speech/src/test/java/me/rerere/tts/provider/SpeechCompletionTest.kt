package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.controller.splitSpeechRequest
import me.rerere.tts.model.AudioFormat
import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import org.junit.Assert.*
import org.junit.Test

class SpeechCompletionTest {
    @Test fun legacyMiniMaxNormalizationMigratesAndExplicitOffWins() {
        val setting = TTSProviderSetting.MiniMax(textNormalization = true)
        val body = buildMiniMaxSpeechRequest(setting, TTSRequest("123"))
        assertEquals("basic", body.getValue("text_normalization_mode").jsonPrimitive.content)
        assertFalse("text_normalization" in body.getValue("voice_setting").jsonObject)
        assertFalse("text_normalization_mode" in buildMiniMaxSpeechRequest(setting, TTSRequest("123", normalization = "off")))
    }
    @Test fun miniMaxQualityFollowsBothModelAndStreamingSupport() {
        for (model in listOf("speech-2.8-hd", "speech-2.8-turbo", "speech-2.6-hd", "speech-2.6-turbo")) {
            val setting = TTSProviderSetting.MiniMax(model = model, streaming = false)
            val request = TTSRequest("123", normalization = "quality", volume = 1.3f)
            assertEquals("quality", buildMiniMaxSpeechRequest(setting, request).getValue("text_normalization_mode").jsonPrimitive.content)
            val fallback = setting.copy(streaming = true).resolveSpeechRequest(request)
            assertEquals("basic", fallback.request.normalization)
            assertTrue("normalization_quality_fell_back_to_basic" in fallback.fallbacks)
        }
        assertEquals("basic", TTSProviderSetting.MiniMax(model = "speech-02-hd", streaming = false)
            .resolveSpeechRequest(TTSRequest("123", normalization = "quality")).request.normalization)
    }
    @Test fun stepNormalizationAndVolumeUseTheirOwnWireFieldsAndFlacKeepsItsFormat() {
        val body = buildStepSpeechRequest(TTSProviderSetting.Step(responseFormat = "flac"), TTSRequest("123", normalization = "enhanced", volume = 1.2f))
        assertEquals("enhanced", body.getValue("text_normalization").jsonPrimitive.content)
        assertEquals(1.2f, body.getValue("volume").jsonPrimitive.float, 0f)
        assertFalse("instruction" in body)
        assertEquals(AudioFormat.FLAC, binarySpeechFormat(body.getValue("response_format").jsonPrimitive.content))
        assertFalse("text_normalization" in buildStepSpeechRequest(TTSProviderSetting.Step(), TTSRequest("123")))
    }
    @Test fun xaiFormatRateAndNormalizationMatchTheConfiguredAudio() {
        val setting = TTSProviderSetting.XAI(format = "wav", sampleRate = 48000, textNormalization = true)
        val body = buildXaiSpeechRequest(setting, TTSRequest("123", normalization = "off"))
        assertFalse(body.getValue("text_normalization").jsonPrimitive.boolean)
        val format = body.getValue("output_format").jsonObject
        assertEquals("wav", format.getValue("codec").jsonPrimitive.content)
        assertEquals(48000, format.getValue("sample_rate").jsonPrimitive.int)
        assertEquals(AudioFormat.WAV, binarySpeechFormat(setting.format))
    }
    @Test fun elevenNumericControlsRequireExplicitCurrentApiFlags() {
        val setting = TTSProviderSetting.ElevenLabs(model = "eleven_v4", apiKey = "fixture")
        val data = parseSpeechCatalogPage("""[{"model_id":"eleven_v4","can_do_text_to_speech":true,"can_use_style":true,"can_use_speaker_boost":true}]""").entries
        val metadata = readSpeechModelMetadata(data, setting.speechModelSource()!!).single()
        val configured = setting.copy(modelMetadata = metadata, style = 0.8f, speakerBoost = true)
        val request = TTSRequest("Hello", delivery = "gentle", style = 0.4f, speakerBoost = false)
        val voice = buildElevenLabsSpeechRequest(configured, request).getValue("voice_settings").jsonObject
        assertEquals(0.4f, voice.getValue("style").jsonPrimitive.float, 0f)
        assertFalse(voice.getValue("use_speaker_boost").jsonPrimitive.boolean)
        val unavailable = configured.copy(apiKey = "changed-account").resolveSpeechRequest(request)
        assertNull(unavailable.request.style); assertNull(unavailable.request.speakerBoost)
        val noCache = buildElevenLabsSpeechRequest(configured.copy(apiKey = "changed-account"), request).getValue("voice_settings").jsonObject
        assertFalse("style" in noCache); assertFalse("use_speaker_boost" in noCache)
    }
    @Test fun openAiCustomVoiceAndAudioSelectionArePreserved() {
        val body = buildOpenAiSpeechRequest(TTSProviderSetting.OpenAI(voice = "voice_fixture", responseFormat = "wav"), TTSRequest("Hello", delivery = "x".repeat(4000)))
        assertEquals("voice_fixture", body.getValue("voice").jsonObject.getValue("id").jsonPrimitive.content)
        assertEquals("wav", body.getValue("response_format").jsonPrimitive.content)
        assertEquals(13, TTSProviderSetting.OpenAI().builtInSpeechVoices().size)
        assertEquals(6, TTSProviderSetting.OpenAI(model = "tts-1").builtInSpeechVoices().size)
        assertTrue(TTSProviderSetting.OpenAI(model = "unverified").builtInSpeechVoices().isEmpty())
    }
    @Test fun gatewaysDoNotGetDuplicateVersionOrEndpointSegments() {
        assertEquals("https://gateway.test/proxy/v1/audio/speech", speechEndpoint("https://gateway.test/proxy/v1/", "/v1/audio/speech"))
        assertEquals("https://gateway.test/v1/audio/speech", speechEndpoint("https://gateway.test/v1/audio/speech", "/audio/speech"))
        assertEquals("https://gateway.test/v1/text-to-speech/my%2Fvoice?output_format=mp3_44100_128",
            elevenLabsSpeechUrl(TTSProviderSetting.ElevenLabs(baseUrl = "https://gateway.test/v1", voiceId = "my/voice")))
    }
    @Test fun qwenLanguageHintIsSingleAndOnlySentOnTheModernRoute() {
        val setting = TTSProviderSetting.Qwen(model = "qwen-audio-3.1-tts-flash", languageHint = "en")
        val input = buildQwenSpeechRequest(setting, TTSRequest("123", volume = 1.2f)).getValue("input").jsonObject
        assertEquals(listOf(JsonPrimitive("en")), input.getValue("language_hints").jsonArray)
        assertEquals(60, input.getValue("volume").jsonPrimitive.int)
        assertFalse("language_hints" in buildQwenSpeechRequest(setting.copy(model = "qwen3-tts-flash"), TTSRequest("123")).getValue("input").jsonObject)
    }
    @Test fun allXaiWrappingStylesSurviveChunkBoundariesWithoutRepeatingEvents() {
        val request = TTSRequest("<slow><soft>" + "hello ".repeat(80) + "[laugh]</soft></slow>", textFormat = SpeechTextFormat.PROVIDER_MARKUP)
        val chunks = splitSpeechRequest(TTSProviderSetting.XAI(), request)
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.text.startsWith("<slow><soft>") && it.text.endsWith("</soft></slow>") })
        assertEquals(1, chunks.count { "[laugh]" in it.text })
        assertEquals("hello", removeSpeechControlMarkup("<slow><soft>hello</soft></slow>"))
    }
}
