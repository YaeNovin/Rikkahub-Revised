package me.rerere.tts.provider

import kotlinx.serialization.json.*
import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import org.junit.Assert.*
import org.junit.Test

class SpeechToolContractTest {
    @Test fun everyRegisteredProviderHasJsonGuidanceWithoutSecrets() {
        val providers = listOf(TTSProviderSetting.OpenAI(apiKey = "secret-sentinel"), TTSProviderSetting.Gemini(),
            TTSProviderSetting.SystemTTS(), TTSProviderSetting.MiniMax(), TTSProviderSetting.MiMo(),
            TTSProviderSetting.Qwen(), TTSProviderSetting.Step(), TTSProviderSetting.Groq(),
            TTSProviderSetting.XAI(), TTSProviderSetting.ElevenLabs(), TTSProviderSetting.FishAudio())
        assertEquals(TTSProviderSetting.Types.size, providers.size)
        providers.forEach { provider ->
            val text = provider.speechToolGuidance()
            val contract = Json.parseToJsonElement(text).jsonObject
            assertEquals("text_to_speech", contract.getValue("tool").jsonPrimitive.content)
            assertEquals(listOf("text"), contract.getValue("required_parameters").jsonArray.map { it.jsonPrimitive.content })
            assertFalse(text.contains("secret-sentinel")); assertFalse(text.contains("private-gateway.test"))
            assertEquals(provider.speechToolCapabilities().model, contract.getValue("model").jsonPrimitive.content)
            val schema = contract.getValue("parameters").jsonObject
            assertEquals("object", schema.getValue("type").jsonPrimitive.content)
            assertEquals(SPEECH_TOOL_CONTRACT_VERSION, contract.getValue("contract_version").jsonPrimitive.int)
            val declared = schema.getValue("properties").jsonObject.keys - "text"
            assertEquals(declared, contract.getValue("optional_parameters").jsonArray.map { it.jsonPrimitive.content }.toSet())
            val usage = Json.parseToJsonElement(provider.speechToolGuidance(includeParameters = false)).jsonObject
            assertEquals(JsonObject(contract.filterKeys { it !in setOf("parameters", "required_parameters", "optional_parameters") }), usage)
            assertTrue(usage.getValue("expression") is JsonObject)
            assertTrue(usage.getValue("policy") is JsonObject)
        }
    }

    @Test fun freeFormDeliveryAcceptsDescriptionsOutsideTheExamplesForEverySupportedProvider() {
        val providers = listOf(TTSProviderSetting.OpenAI(), TTSProviderSetting.Gemini(),
            TTSProviderSetting.Gemini(model = "gemini-3.8-flash-tts"), TTSProviderSetting.MiMo(),
            TTSProviderSetting.Step(model = "stepaudio-3-tts"), TTSProviderSetting.Qwen(model = "qwen-audio-3.1-tts-flash"),
            TTSProviderSetting.ElevenLabs(model = "eleven_v4"), TTSProviderSetting.FishAudio(), TTSProviderSetting.Groq())
        val description = "gentle curiosity, then quiet relief"
        providers.forEach { setting ->
            val caps = setting.speechToolCapabilities()
            val property = caps.parameterProperties().getValue("delivery").jsonObject
            assertFalse("enum" in property)
            assertTrue(property.getValue("examples").jsonArray.isNotEmpty())
            assertEquals(description, setting.resolveSpeechRequest(TTSRequest("Hello", delivery = description)).request.delivery)
            val expression = caps.manifest().getValue("expression").jsonObject
            assertEquals("free_text", expression.getValue("delivery_mode").jsonPrimitive.content)
            assertFalse(expression.getValue("examples_are_exhaustive").jsonPrimitive.boolean)
        }
    }

    @Test fun exampleCatalogIsPackagedAndDoesNotShareOneVocabularyAcrossProviders() {
        assertTrue(SpeechExpressionCatalog.available)
        assertEquals("2026-12-02", SpeechExpressionCatalog.reviewed)
        val fish = TTSProviderSetting.FishAudio().speechToolCapabilities()
        val eleven = TTSProviderSetting.ElevenLabs(model = "eleven_v4").speechToolCapabilities()
        val groq = TTSProviderSetting.Groq().speechToolCapabilities()
        assertTrue(fish.tagExamples().contains("[whispers sweetly]"))
        assertTrue(eleven.tagExamples().contains("[curious]"))
        assertTrue(groq.tagExamples().contains("[cheerful]"))
        assertNotEquals(fish.tagExamples(), eleven.tagExamples())
        assertNotEquals(eleven.tagExamples(), groq.tagExamples())
        val qwen = TTSProviderSetting.Qwen(model = "qwen-audio-3.1-tts-flash").speechToolCapabilities()
        assertTrue(qwen.tagExamples().contains("[excited]"))
        assertFalse(qwen.tagExamples().contains("[happy]"))
        assertTrue(TTSProviderSetting.Groq(model = "orpheus-arabic-saudi").speechToolCapabilities().tagExamples().isEmpty())
    }

    @Test fun documentedEnumAndFreeTextRemainSeparateAfterModelSwitches() {
        val expressive = TTSProviderSetting.MiniMax(model = "speech-2.6-hd")
        val values = expressive.speechToolCapabilities().parameterProperties().getValue("emotion").jsonObject.getValue("enum").jsonArray
        assertEquals(9, values.size)
        assertEquals("fluent", expressive.resolveSpeechRequest(TTSRequest("Hello", emotion = "fluent")).request.emotion)
        val next = expressive.copy(model = "speech-2.8-hd")
        assertEquals(7, next.speechToolCapabilities().emotions.size)
        assertNull(next.resolveSpeechRequest(TTSRequest("Hello", emotion = "whisper")).request.emotion)
        assertNull(next.resolveSpeechRequest(TTSRequest("Hello", emotion = "arbitrary expressive words")).request.emotion)
        assertTrue(TTSProviderSetting.OpenAI(model = "tts-1").speechToolCapabilities().tagExamples().isEmpty())
    }

    @Test fun openAiSnapshotsAndLegacyModelsHaveDifferentCapabilities() {
        val expressive = TTSProviderSetting.OpenAI(model = "gateway/gpt-4o-mini-tts-2025-12-15").speechToolCapabilities()
        assertEquals(SpeechDelivery.INSTRUCTIONS, expressive.delivery)
        assertEquals("gateway/gpt-4o-mini-tts-2025-12-15", expressive.model)
        assertFalse("delivery" in TTSProviderSetting.OpenAI(model = "tts-1-hd").speechToolCapabilities().optionalParameters)
        assertFalse(TTSProviderSetting.OpenAI(model = "gpt-4o-mini-tts-unverified").speechToolCapabilities().recognized)
    }

    @Test fun modernAndLegacyGeminiUseDifferentControlChannels() {
        for (model in listOf("gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts", "gemini-3.1-flash-tts-preview")) {
            assertEquals(SpeechDelivery.GEMINI_PROMPT, TTSProviderSetting.Gemini(model = model).speechToolCapabilities().delivery)
        }
        for (model in listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts")) {
            assertEquals(SpeechDelivery.GEMINI_METADATA, TTSProviderSetting.Gemini(model = model).speechToolCapabilities().delivery)
        }
        assertFalse(TTSProviderSetting.Gemini(model = "gemini-4-carbon").speechToolCapabilities().recognized)
    }

    @Test fun allMiniMaxModelsRecognizedButOnly28AdvertisesInterjections() {
        SpeechModels.miniMax.forEach { model ->
            val caps = TTSProviderSetting.MiniMax(model = "vendor/$model").speechToolCapabilities()
            assertTrue(caps.recognized)
            assertEquals(if (model.startsWith("speech-2.8-")) SpeechMarkup.MINIMAX else SpeechMarkup.MINIMAX_PAUSE, caps.markup)
            assertTrue("emotion" in caps.optionalParameters)
        }
    }

    @Test fun mimoSingingIsNotInheritedByDesignOrClone() {
        SpeechModels.miMoTts.forEach { model ->
            val caps = TTSProviderSetting.MiMo(model = model).speechToolCapabilities()
            assertEquals(SpeechDelivery.MIMO_USER, caps.delivery)
            assertEquals(model == "mimo-v2.5-tts", caps.singing)
        }
    }

    @Test fun stepModelInstructionLimitsDifferAndLegacyHasNone() {
        assertEquals(200, TTSProviderSetting.Step(model = "stepaudio-2.5-tts").speechToolCapabilities().maxDeliveryChars)
        assertEquals(500, TTSProviderSetting.Step(model = "stepaudio-3-tts").speechToolCapabilities().maxDeliveryChars)
        for (model in listOf("step-tts-mini", "step-tts-vivid", "step-tts-2")) {
            assertFalse("delivery" in TTSProviderSetting.Step(model = model).speechToolCapabilities().optionalParameters)
        }
    }

    @Test fun groqArabicMustNotInheritEnglishDirections() {
        assertEquals(SpeechDelivery.SQUARE_CUE, TTSProviderSetting.Groq().speechToolCapabilities().delivery)
        assertEquals(SpeechMarkup.NONE, TTSProviderSetting.Groq(model = "canopylabs/orpheus-arabic-saudi").speechToolCapabilities().markup)
    }

    @Test fun fishAndElevenGenerationsUseDistinctMarkup() {
        assertEquals(SpeechMarkup.FISH_S1, TTSProviderSetting.FishAudio(model = "s1").speechToolCapabilities().markup)
        for (model in listOf("s2-pro", "s2.1-pro", "s2.1-pro-free")) {
            assertEquals(SpeechDelivery.SQUARE_CUE, TTSProviderSetting.FishAudio(model = model).speechToolCapabilities().delivery)
        }
        for (model in listOf("eleven_v3", "eleven_v4")) {
            assertEquals(SpeechMarkup.SQUARE, TTSProviderSetting.ElevenLabs(model = model).speechToolCapabilities().markup)
        }
        assertEquals(SpeechMarkup.ELEVEN_BREAK, TTSProviderSetting.ElevenLabs().speechToolCapabilities().markup)
    }

    @Test fun qwenHttpModelHasDedicatedInstructionAndLegacyDoesNot() {
        for (model in listOf("qwen-audio-3.0-tts-plus", "qwen-audio-3.0-tts-flash", "qwen-audio-3.1-tts-plus", "qwen-audio-3.1-tts-flash")) {
            assertEquals(SpeechDelivery.QWEN_INSTRUCTION, TTSProviderSetting.Qwen(model = model).speechToolCapabilities().delivery)
        }
        assertFalse("delivery" in TTSProviderSetting.Qwen().speechToolCapabilities().optionalParameters)
    }

    @Test fun unknownModelsDropOptionsWithoutTouchingPlainText() {
        val setting = TTSProviderSetting.OpenAI(model = "private-model")
        val text = "说明（保留） [1] /a/ 与 x+y"
        val result = setting.resolveSpeechRequest(TTSRequest(text, delivery = "whisper", emotion = "happy", speed = 1.2f, pitch = 2))
        assertEquals(text, result.request.text)
        assertEquals(setOf("delivery_unsupported", "emotion_unsupported", "speed_unsupported", "pitch_unsupported"), result.fallbacks.toSet())
        assertEquals(TTSRequest(text), result.request)
    }

    @Test fun explicitlyMarkedUnsupportedMarkupFallsBackToWords() {
        val result = TTSProviderSetting.Groq(model = "canopylabs/orpheus-arabic-saudi")
            .resolveSpeechRequest(TTSRequest("[sigh]Hello <whisper>there</whisper>.", textFormat = SpeechTextFormat.PROVIDER_MARKUP))
        assertEquals("Hello there.", result.request.text)
        assertTrue("inline_markup_removed" in result.fallbacks)
    }

    @Test fun olderMiniMaxDropsInterjectionsButKeepsPauseAndPronunciation() {
        val result = TTSProviderSetting.MiniMax(model = "speech-2.6-hd").resolveSpeechRequest(
            TTSRequest("(sighs)Hello<#0.3#>(lɪv).", textFormat = SpeechTextFormat.PROVIDER_MARKUP))
        assertEquals("Hello<#0.3#>(lɪv).", result.request.text)
        assertTrue("interjections_unsupported" in result.fallbacks)
    }

    @Test(expected = IllegalArgumentException::class) fun nonFiniteSpeedIsRejected() {
        TTSProviderSetting.OpenAI().resolveSpeechRequest(TTSRequest("hello", speed = Float.NaN))
    }
    @Test(expected = IllegalArgumentException::class) fun outOfRangeSpeedIsNotSilentlyClamped() {
        TTSProviderSetting.XAI().resolveSpeechRequest(TTSRequest("hello", speed = 2f))
    }
    @Test(expected = IllegalArgumentException::class) fun realtimeModelsAreNotSentToHttpSpeech() {
        TTSProviderSetting.Qwen(model = "qwen3-tts-flash-realtime").resolveSpeechRequest(TTSRequest("hello"))
    }
    @Test(expected = IllegalArgumentException::class) fun markupOnlyFallbackDoesNotQueueEmptyAudio() {
        TTSProviderSetting.OpenAI(model = "tts-1").resolveSpeechRequest(TTSRequest("[sigh]", textFormat = SpeechTextFormat.PROVIDER_MARKUP))
    }
}
