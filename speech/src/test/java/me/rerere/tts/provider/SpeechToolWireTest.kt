package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.TTSRequest
import org.junit.Assert.*
import org.junit.Test

class SpeechToolWireTest {
    @Test fun systemPitchUsesSemitonesAndOmittedOptionsKeepTheConfiguredRatios() {
        val setting = TTSProviderSetting.SystemTTS(speechRate = 0.9f, pitch = 0.8f)
        assertEquals(SystemSpeechParameters(0.9f, 0.8f), buildSystemSpeechParameters(setting, TTSRequest("Hello")))
        val override = buildSystemSpeechParameters(setting, TTSRequest("Hello", speed = 1.2f, pitch = 12))
        assertEquals(1.2f, override.speechRate, 0f)
        assertEquals(2f, override.pitchRatio, 0f)
    }
    @Test fun qwenModelSwitchReplacesOnlyTheKnownEndpointSuffix() {
        val base = "https://regional.test/workspace/api/v1"
        val old = TTSProviderSetting.Qwen(baseUrl = base + "/services/aigc/multimodal-generation/generation")
        assertEquals(base + "/services/audio/tts/SpeechSynthesizer",
            qwenSpeechUrl(old.copy(model = "qwen-audio-3.1-tts-plus")))
        assertEquals(base + "/services/aigc/multimodal-generation/generation",
            qwenSpeechUrl(old.copy(baseUrl = base + "/services/audio/tts/SpeechSynthesizer")))
    }
    @Test fun openAiInstructionsOnlyReachTheSupportedModel() {
        val request = TTSRequest("Hello", delivery = "whisper", speed = 1.1f)
        val modern = buildOpenAiSpeechRequest(TTSProviderSetting.OpenAI(), request)
        assertEquals("whisper", modern.getValue("instructions").jsonPrimitive.content)
        assertEquals("Hello", modern.getValue("input").jsonPrimitive.content)
        assertFalse(buildOpenAiSpeechRequest(TTSProviderSetting.OpenAI(model = "tts-1"), request).containsKey("instructions"))
    }
    @Test fun gemini38MetadataDoesNotPolluteTheVerbatimTranscript() {
        val body = buildGeminiSpeechRequest(TTSProviderSetting.Gemini(model = "gemini-3.8-flash-tts"), TTSRequest("Hello", delivery = "cheerful"))
        val part = body.getValue("contents").jsonArray.single().jsonObject.getValue("parts").jsonArray.single().jsonObject
        assertEquals("Hello", part.getValue("text").jsonPrimitive.content)
        assertEquals("cheerful", part.getValue("speech_metadata").jsonObject.getValue("style").jsonPrimitive.content)
        val config = body.getValue("generationConfig").jsonObject
        assertEquals("Kore", config.getValue("speechConfig").jsonObject.getValue("voiceConfig").jsonObject.getValue("voice").jsonPrimitive.content)
        assertEquals("AUDIO_L16", config.getValue("responseFormat").jsonObject.getValue("audio").jsonObject.getValue("mimeType").jsonPrimitive.content)
        assertEquals(setOf("contents", "generationConfig"), body.keys)
    }
    @Test fun legacyGeminiKeepsItsPromptControlAndCurrentVoice() {
        val body = buildGeminiSpeechRequest(TTSProviderSetting.Gemini(voiceName = "Kore"), TTSRequest("Hello", delivery = "cheerful"))
        val part = body.getValue("contents").jsonArray.single().jsonObject.getValue("parts").jsonArray.single().jsonObject
        assertFalse(part.containsKey("speech_metadata"))
        assertTrue(part.getValue("text").jsonPrimitive.content.endsWith("Transcript:\nHello"))
        assertTrue(body.toString().contains("Kore"))
        assertFalse(body.getValue("generationConfig").jsonObject.containsKey("responseFormat"))
    }
    @Test fun mimoPerCallDeliveryOverridesOnlyStyleAndNotVoiceDesign() {
        val setting = TTSProviderSetting.MiMo(model = "mimo-v2.5-tts-voicedesign", voiceDesign = "A low voice", styleInstruction = "old style")
        val body = buildMiMoSpeechRequest(setting, TTSRequest("[轻笑](温柔)你好。", delivery = "new style"))
        val messages = body.getValue("messages").jsonArray
        assertEquals("A low voice\nnew style", messages[0].jsonObject.getValue("content").jsonPrimitive.content)
        assertEquals("[轻笑](温柔)你好。", messages[1].jsonObject.getValue("content").jsonPrimitive.content)
        assertEquals("old style", setting.styleInstruction)
        assertFalse(body.getValue("audio").jsonObject.containsKey("voice"))
    }
    @Test fun unknownMimoUsesOnlyBasicVoiceAndAudioFields() {
        val body = buildMiMoSpeechRequest(TTSProviderSetting.MiMo(model = "private-tts", voice = "my-voice", styleInstruction = "not supported").normalized(), TTSRequest("Hello", delivery = "ignored"))
        assertEquals(1, body.getValue("messages").jsonArray.size)
        assertEquals("my-voice", body.getValue("audio").jsonObject.getValue("voice").jsonPrimitive.content)
        assertFalse(body.toString().contains("ignored"))
    }
    @Test fun miniMaxOverridesAreTypedAndDoNotChangePersistentSettings() {
        val setting = TTSProviderSetting.MiniMax(speed = 1f, pitch = 0)
        val body = buildMiniMaxSpeechRequest(setting, TTSRequest("Hello", emotion = "happy", speed = 1.3f, pitch = 4))
        val voice = body.getValue("voice_setting").jsonObject
        assertEquals(1.3f, voice.getValue("speed").jsonPrimitive.float)
        assertEquals(4, voice.getValue("pitch").jsonPrimitive.int)
        assertEquals("happy", voice.getValue("emotion").jsonPrimitive.content)
        assertEquals(1f, setting.speed)
    }
    @Test fun stepUsesRestFieldNamesAndNeverSendsLegacyInstruction() {
        val old = buildStepSpeechRequest(TTSProviderSetting.Step(instruction = "stale"), TTSRequest("Hello", delivery = "ignored"))
        assertTrue(old.containsKey("response_format")); assertTrue(old.containsKey("sample_rate"))
        assertFalse(old.containsKey("responseFormat")); assertFalse(old.containsKey("sampleRate")); assertFalse(old.containsKey("instruction"))
        val modern = buildStepSpeechRequest(TTSProviderSetting.Step(model = "stepaudio-3-tts"), TTSRequest("Hello", delivery = "speak warmly"))
        assertEquals("speak warmly", modern.getValue("instruction").jsonPrimitive.content)
    }
    @Test fun fishS2AndElevenV4CompileDirectionsIntoTheirOwnText() {
        val request = TTSRequest("Hello", delivery = "whisper", speed = 1.1f)
        val fish = buildFishSpeechRequest(TTSProviderSetting.FishAudio(), request)
        assertEquals("[whisper] Hello", fish.getValue("text").jsonPrimitive.content)
        assertEquals(1.1f, fish.getValue("prosody").jsonObject.getValue("speed").jsonPrimitive.float)
        val eleven = buildElevenLabsSpeechRequest(TTSProviderSetting.ElevenLabs(model = "eleven_v4"), request)
        assertEquals("[whisper] Hello", eleven.getValue("text").jsonPrimitive.content)
        assertEquals(1.1f, eleven.getValue("voice_settings").jsonObject.getValue("speed").jsonPrimitive.float)
        assertEquals("Hello", buildFishSpeechRequest(TTSProviderSetting.FishAudio(model = "s1"), request).getValue("text").jsonPrimitive.content)
    }
    @Test fun groqArabicNeverGetsEnglishDirections() {
        val body = buildGroqSpeechRequest(TTSProviderSetting.Groq(model = "canopylabs/orpheus-arabic-saudi"), TTSRequest("Hello", delivery = "cheerful"))
        assertEquals("Hello", body.getValue("input").jsonPrimitive.content)
        assertEquals(setOf("model", "input", "voice", "response_format"), body.keys)
    }
    @Test fun qwenModernHttpRouteUsesItsOwnFieldsWithoutChangingHost() {
        val setting = TTSProviderSetting.Qwen(model = "qwen-audio-3.1-tts-flash", baseUrl = "https://workspace.test/api/v1", voice = "longanhuan_v3.1")
        val input = buildQwenSpeechRequest(setting, TTSRequest("Hello", delivery = "speak slowly", speed = 0.8f, pitch = 12)).getValue("input").jsonObject
        assertEquals("speak slowly", input.getValue("instruction").jsonPrimitive.content)
        assertEquals("pcm", input.getValue("format").jsonPrimitive.content)
        assertEquals(24000, input.getValue("sample_rate").jsonPrimitive.int)
        assertEquals(2.0, input.getValue("pitch").jsonPrimitive.double, 0.001)
        assertFalse(input.containsKey("instructions")); assertFalse(input.containsKey("language_type"))
        assertEquals("https://workspace.test/api/v1/services/audio/tts/SpeechSynthesizer", qwenSpeechUrl(setting))
        assertEquals(qwenSpeechUrl(setting), qwenSpeechUrl(setting.copy(baseUrl = qwenSpeechUrl(setting))))
        assertFalse(buildQwenSpeechRequest(TTSProviderSetting.Qwen(), TTSRequest("Hello", delivery = "ignored")).toString().contains("ignored"))
    }
    @Test fun xaiOnlyReceivesDocumentedSpeedAndRetainsChosenVoice() {
        val body = buildXaiSpeechRequest(TTSProviderSetting.XAI(voiceId = "eve"), TTSRequest("Hello", delivery = "ignored", speed = 1.2f))
        assertEquals(setOf("text", "voice_id", "language", "speed"), body.keys)
        assertEquals("eve", body.getValue("voice_id").jsonPrimitive.content)
    }
}
