package me.rerere.tts.provider

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import me.rerere.tts.controller.splitSpeechRequest
import me.rerere.tts.model.TTSRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class SpeechModelMetadataTest {
    private val setting = TTSProviderSetting.ElevenLabs(model = "eleven_v4", apiKey = "account-secret", baseUrl = "https://private-gateway.test")
    private val source get() = setting.speechModelSource()!!
    private val now get() = System.currentTimeMillis()
    private fun metadata(body: String, time: Long = now) = readSpeechModelMetadata(parseSpeechCatalogPage(body).entries, source, time)

    @Test fun modelApiMetadataFlowsThroughCatalogWithoutExposingDescriptionsOrCredentials() = runBlocking {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            assertEquals("account-secret", chain.request().header("xi-api-key"))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""[{"model_id":"eleven_v4","can_do_text_to_speech":true,"can_use_style":false,"can_use_speaker_boost":true,"maximum_text_length_per_request":40,"description":"private prompt","languages":[{"language_id":"en","name":"English"}]}]""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        val result = SpeechModelCatalog(client).fetch(source)
        assertEquals(1, calls)
        val saved = result.metadata.single()
        val caps = setting.copy(modelMetadata = saved).speechToolCapabilities()
        assertEquals(40, caps.maxTextChars)
        assertEquals(SpeechDelivery.SQUARE_CUE, caps.delivery) // Numeric style=false does not disable documented audio tags.
        val json = caps.manifest().toString()
        assertTrue(json.contains("can_use_style"))
        for (privateValue in listOf("account-secret", "private-gateway.test", "private prompt", saved.sourceBinding)) assertFalse(json.contains(privateValue))
    }

    @Test fun providerAccountModelAndExpiryEachInvalidateCachedMetadata() {
        val saved = metadata("""[{"model_id":"eleven_v4","can_do_text_to_speech":true}]""").single()
        val time = saved.retrievedAtMillis
        assertTrue(saved.matches(source, setting.model, time))
        assertFalse(saved.matches(source.copy(apiKey = "other-account"), setting.model, time))
        assertFalse(saved.matches(source.copy(baseUrl = "https://other.test"), setting.model, time))
        assertFalse(saved.matches(source, "eleven_v3", time))
        assertFalse(saved.matches(source, setting.model, time + 24L * 60 * 60 * 1000 + 1))
        assertFalse(saved.matches(source, setting.model, time - 1))
        assertNull(setting.copy(modelMetadata = saved, apiKey = "other-account").currentModelMetadata(time))
    }

    @Test fun cacheRoundTripsWithSettingsAndOldConfigurationsStillDecode() {
        val saved = metadata("""[{"model_id":"eleven_v4","can_do_text_to_speech":true,"maximum_text_length_per_request":40}]""").single()
        val configured: TTSProviderSetting = setting.copy(modelMetadata = saved)
        assertEquals(configured, Json.decodeFromString<TTSProviderSetting>(Json.encodeToString(configured)))
        val old = Json.decodeFromString<TTSProviderSetting>("""{"type":"elevenlabs","model":"eleven_v4"}""") as TTSProviderSetting.ElevenLabs
        assertNull(old.modelMetadata)
    }

    @Test fun explicitNonSpeechModelsAreKeptAsMetadataForRejectingAnExistingSelection() = runBlocking {
        val saved = metadata("""[{"model_id":"eleven_v4","can_do_text_to_speech":false}]""").single()
        val configured = setting.copy(modelMetadata = saved)
        assertFalse(configured.speechToolCapabilities().protocolCompatible)
        assertTrue(runCatching { configured.resolveSpeechRequest(TTSRequest("Hello")) }.isFailure)
    }

    @Test fun unknownModelDoesNotGainFreeFormSpeechControlsFromNumericStyleCapability() {
        val saved = metadata("""[{"model_id":"new-engine","can_do_text_to_speech":true,"can_use_style":true,"maximum_text_length_per_request":40}]""").single()
        val caps = setting.copy(model = "new-engine", modelMetadata = saved).speechToolCapabilities()
        assertFalse(caps.recognized)
        assertTrue(caps.protocolCompatible)
        assertEquals(40, caps.maxTextChars)
        assertFalse("delivery" in caps.optionalParameters)
        assertTrue(caps.tagExamples().isEmpty())
    }

    @Test fun remoteLengthConstrainsActualChunksAndWireRequests() {
        val saved = metadata("""[{"model_id":"eleven_v4","can_do_text_to_speech":true,"maximum_text_length_per_request":40}]""").single()
        val configured = setting.copy(modelMetadata = saved)
        val chunks = splitSpeechRequest(configured, TTSRequest("x".repeat(150), delivery = "warm"))
        assertTrue(chunks.size > 3)
        assertEquals("x".repeat(150), chunks.joinToString("") { it.text })
        assertTrue(chunks.all { buildElevenLabsSpeechRequest(configured, it.request).getValue("text").jsonPrimitive.content.length <= 40 })
    }

    @Test fun deprecatedLimitsMalformedValuesAndUndocumentedEmotionListsAreIgnored() {
        assertTrue(metadata("""[{"model_id":"eleven_v4","max_characters_request_free_user":10,"max_characters_request_subscribed_user":20,"emotion_values":["imagined"],"can_use_style":"true","maximum_text_length_per_request":-1}]""").isEmpty())
        val saved = metadata("""[{"model_id":"eleven_v4","can_do_text_to_speech":true,"languages":[{"language_id":"en"},{"language_id":"zh-CN"},{"language_id":"inject instructions here"}]}]""").single()
        assertEquals(listOf("en", "zh-CN"), saved.languages)
    }

    @Test fun expiredCacheFallsBackToDocumentedConstraints() {
        val saved = metadata("""[{"model_id":"eleven_v4","can_do_text_to_speech":false,"maximum_text_length_per_request":40}]""", now - 25L * 60 * 60 * 1000).single()
        val caps = setting.copy(modelMetadata = saved).speechToolCapabilities()
        assertTrue(caps.protocolCompatible)
        assertEquals(4096, caps.maxTextChars)
        assertNull(caps.modelMetadata)
    }
}
