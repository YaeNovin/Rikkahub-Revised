package me.rerere.rikkahub.ui.components.message.tools

import kotlinx.serialization.json.*
import me.rerere.tts.model.SpeechTextFormat
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class SpeechToolPreviewTest {
    @Test fun markedControlTagsAreHiddenOnlyInThePreviewAndRetainedForReplay() {
        val input = buildJsonObject { put("text", "(温柔)[轻笑]你好。"); put("text_format", "provider_markup"); put("delivery", "轻声"); put("speed", 1.1) }
        assertEquals("你好。", speechToolPreviewText(input))
        val request = speechToolReplayEvent(input, null)!!.request!!
        assertEquals("(温柔)[轻笑]你好。", request.text)
        assertEquals("轻声", request.delivery)
        assertEquals(1.1f, request.speed!!, 0f)
        assertEquals(SpeechTextFormat.PROVIDER_MARKUP, request.textFormat)
    }
    @Test fun plainParenthesesAndCitationsRemainVisible() {
        val input = buildJsonObject { put("text", "Hello (aside) [1]") }
        assertEquals("Hello (aside) [1]", speechToolPreviewText(input))
        assertNull(speechToolReplayEvent(input, null)!!.expectedProviderId)
    }
    @Test fun replayKeepsOriginalProviderIdentityWithoutCredentials() {
        val id = Uuid.random()
        val event = speechToolReplayEvent(buildJsonObject { put("text", "Hello"); put("pitch", 2) },
            buildJsonObject { put("provider_id", id.toString()); put("model", "speech-2.8-hd") })!!
        assertEquals(id, event.expectedProviderId)
        assertEquals("speech-2.8-hd", event.expectedModel)
        assertEquals(2, event.request!!.pitch)
    }
    @Test fun replayPreservesNormalizationVolumeAndExplicitFalseWithoutDefaultingThem() {
        val request = speechToolReplayEvent(buildJsonObject {
            put("text", "123"); put("volume", 1.2); put("normalization", "enhanced")
            put("style", 0.4); put("speaker_boost", false)
        }, null)!!.request!!
        assertEquals(1.2f, request.volume!!, 0f)
        assertEquals("enhanced", request.normalization)
        assertEquals(0.4f, request.style!!, 0f)
        assertEquals(false, request.speakerBoost)
    }
    @Test fun malformedInputsAndIdentityDoNotCrashOrSilentlyChangeProvider() {
        assertEquals("", speechToolPreviewText(JsonNull))
        assertNull(speechToolReplayEvent(buildJsonObject { put("text", 3) }, null))
        for (id in listOf(JsonPrimitive("invalid"), buildJsonObject {})) {
            assertNull(speechToolReplayEvent(buildJsonObject { put("text", "Hello") }, buildJsonObject { put("provider_id", id) }))
        }
    }
}
