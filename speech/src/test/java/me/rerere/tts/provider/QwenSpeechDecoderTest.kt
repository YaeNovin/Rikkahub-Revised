package me.rerere.tts.provider

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class QwenSpeechDecoderTest {
    private fun decoder() = QwenSpeechDecoder("qwen-audio-3.1-tts-flash", "voice")
    private val audio = """{"output":{"audio":{"data":"AQID"},"finish_reason":null}}"""

    @Test fun finalEventWithoutAudioAndTrailingBlankLineCompletesTheStream() = runBlocking {
        val decoder = decoder()
        val chunks = mutableListOf<me.rerere.tts.model.AudioChunk>()
        val source = Buffer().writeUtf8("data: $audio\n\ndata: {\"output\":{\"finish_reason\":\"stop\"}}")
        readSpeechEvents(source).collect { decoder.decode(it.data, it.type)?.let(chunks::add) }
        decoder.finish()
        assertArrayEquals(byteArrayOf(1, 2, 3), chunks.first().data)
        assertTrue(chunks.last().isLast)
        assertEquals(24000, chunks.first().sampleRate)
    }
    @Test(expected = IllegalStateException::class) fun businessFailureInsideHttp200IsNotIgnored() {
        decoder().decode("""{"code":"InvalidParameter","message":"private request contents"}""")
    }
    @Test(expected = IllegalStateException::class) fun truncatedStreamsDoNotCountAsSuccess() {
        decoder().apply { decode(audio); finish() }
    }
    @Test(expected = IllegalStateException::class) fun completedButEmptyStreamsDoNotCountAsSuccess() {
        decoder().apply { decode("""{"output":{"finish_reason":"stop"}}"""); finish() }
    }
    @Test(expected = IllegalStateException::class) fun malformedAudioIsNotSwallowed() {
        decoder().decode("""{"output":{"audio":{"data":"not base64!"}}}""")
    }
    @Test fun usageAndDoneEventsAreAcceptedWithoutProducingFalseAudio() {
        val decoder = decoder()
        assertNull(decoder.decode("""{"usage":{"characters":3}}"""))
        decoder.decode(audio)
        assertNull(decoder.decode("[DONE]"))
        decoder.finish()
    }
}
