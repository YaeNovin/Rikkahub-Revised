package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.TTSProviderSetting
import me.rerere.tts.provider.speechToolCapabilities
import org.junit.Assert.*
import org.junit.Test

class TextToSpeechToolTest {
    @Test fun schemaGuidanceAndExecutionShareOneModelSnapshot() = runBlocking {
        val provider = TTSProviderSetting.MiniMax(model = "speech-2.8-hd", apiKey = "secret-sentinel")
        var spoken: TTSRequest? = null
        val tool = createTextToSpeechTool(provider, { provider }) { request, selected ->
            assertEquals(provider, selected); spoken = request
        }
        val schema = tool.parameters() as InputSchema.Obj
        assertEquals(listOf("text"), schema.required)
        assertTrue(setOf("emotion", "speed", "pitch").all { it in schema.properties })
        assertFalse("delivery" in schema.properties)
        val guidance = tool.systemPrompt(Model(), emptyList())
        assertFalse(guidance.contains("secret-sentinel"))
        assertEquals(provider.speechToolCapabilities().manifest(), Json.parseToJsonElement(guidance))
        val publishedSchema = Json.parseToJsonElement(guidance).jsonObject.getValue("parameters").jsonObject
        assertEquals(schema.properties, publishedSchema.getValue("properties"))
        assertEquals(schema.required, publishedSchema.getValue("required").jsonArray.map { it.jsonPrimitive.content })
        val descriptionContract = Json.parseToJsonElement(tool.description.substringAfter('\n')).jsonObject
        assertEquals("speech-2.8-hd", descriptionContract.getValue("model").jsonPrimitive.content)
        assertFalse(descriptionContract.keys.any { it in setOf("parameters", "required_parameters", "optional_parameters") })
        assertEquals(JsonObject(Json.parseToJsonElement(guidance).jsonObject.filterKeys {
            it !in setOf("parameters", "required_parameters", "optional_parameters")
        }), descriptionContract)
        assertFalse(tool.description.contains("secret-sentinel"))
        val output = tool.execute(buildJsonObject { put("text", "你好"); put("emotion", "happy"); put("speed", 1.2); put("pitch", 3) })
        assertEquals(TTSRequest("你好", emotion = "happy", speed = 1.2f, pitch = 3), spoken)
        val result = Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject
        assertEquals("queued", result.getValue("status").jsonPrimitive.content)
        assertFalse(result.getValue("playback_confirmed").jsonPrimitive.boolean)
        assertEquals(provider.id.toString(), result.getValue("provider_id").jsonPrimitive.content)
    }

    @Test fun legacyTextOnlyCallsRemainValidAndPreservePunctuation() = runBlocking {
        val provider = TTSProviderSetting.MiMo()
        val text = "你好，(说明) [1] /a/。"
        var spoken: TTSRequest? = null
        val tool = createTextToSpeechTool(provider, { provider }) { request, _ -> spoken = request }
        tool.execute(buildJsonObject { put("text", text) })
        assertEquals(TTSRequest(text), spoken)
    }

    @Test fun providerMarkupBypassesMarkdownLinkStripping() = runBlocking {
        val provider = TTSProviderSetting.MiMo()
        var spoken: TTSRequest? = null
        val tool = createTextToSpeechTool(provider, { provider }) { request, _ -> spoken = request }
        tool.execute(buildJsonObject { put("text", "[轻笑](温柔)你好。"); put("text_format", "provider_markup"); put("delivery", "轻柔") })
        assertEquals("[轻笑](温柔)你好。", spoken?.text)
        assertEquals("轻柔", spoken?.delivery)
        assertEquals(SpeechTextFormat.PROVIDER_MARKUP, spoken?.textFormat)
    }

    @Test fun unsupportedAndUnknownOptionsAreReportedAndNeverForwarded() = runBlocking {
        val provider = TTSProviderSetting.OpenAI(model = "private-tts")
        var spoken: TTSRequest? = null
        val tool = createTextToSpeechTool(provider, { provider }) { request, _ -> spoken = request }
        val output = tool.execute(buildJsonObject {
            put("text", "Hello"); put("delivery", "whisper"); put("speed", 1.2); put("voice", "unrequested-voice")
        }).single() as UIMessagePart.Text
        assertEquals(TTSRequest("Hello"), spoken)
        val fallbacks = Json.parseToJsonElement(output.text).jsonObject.getValue("fallbacks").jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(setOf("delivery_unsupported", "speed_unsupported", "unknown_parameters_omitted"), fallbacks)
    }

    @Test fun invalidTypesAndRangesNeverQueueAudio() = runBlocking {
        val provider = TTSProviderSetting.MiniMax()
        var count = 0
        val tool = createTextToSpeechTool(provider, { provider }) { _, _ -> count++ }
        for (input in listOf("{}", "[]", "{\"text\":1}", "{\"text\":\"\"}",
            "{\"text\":\"Hello\",\"speed\":\"1.2\"}", "{\"text\":\"Hello\",\"speed\":3}",
            "{\"text\":\"Hello\",\"pitch\":1.5}", "{\"text\":\"Hello\",\"text_format\":\"html\"}",
            "{\"text\":\"Hello\",\"volume\":11}", "{\"text\":\"Hello\",\"normalization\":true}",
            "{\"text\":\"Hello\",\"speaker_boost\":\"false\"}")) {
            assertTrue(input, runCatching { tool.execute(Json.parseToJsonElement(input)) }.isFailure)
        }
        assertEquals(0, count)
    }

    @Test fun changedProviderOrVoiceRejectsOldSnapshotBeforeQueueing() = runBlocking {
        val original = TTSProviderSetting.OpenAI()
        var current: TTSProviderSetting? = original
        val tool = createTextToSpeechTool(original, { current }) { _, _ -> fail("Stale tool must not enqueue") }
        for (replacement in listOf(original.copy(voice = "different-voice"), original.copy(model = "tts-1"), TTSProviderSetting.OpenAI(), null)) {
            current = replacement
            assertTrue(runCatching { tool.execute(buildJsonObject { put("text", "Hello") }) }.isFailure)
        }
    }

    @Test fun noSelectedProviderAdvertisesDisabledAndCannotQueue() = runBlocking {
        val tool = createTextToSpeechTool(null, { null }) { _, _ -> fail("No provider") }
        assertFalse(Json.parseToJsonElement(tool.systemPrompt(Model(), emptyList())).jsonObject.getValue("enabled").jsonPrimitive.boolean)
        assertTrue(runCatching { tool.execute(buildJsonObject { put("text", "Hello") }) }.isFailure)
    }

    @Test fun invalidLaterChunksAreRejectedBeforeQueueing() = runBlocking {
        val provider = TTSProviderSetting.XAI()
        val tool = createTextToSpeechTool(provider, { provider }) { _, _ -> fail("Unbalanced range") }
        assertTrue(runCatching { tool.execute(buildJsonObject {
            put("text", "hello ".repeat(40) + "<whisper>open range"); put("text_format", "provider_markup")
        }) }.isFailure)
    }
}
