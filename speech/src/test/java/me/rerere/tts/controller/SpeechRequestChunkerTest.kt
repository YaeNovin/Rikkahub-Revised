package me.rerere.tts.controller

import me.rerere.tts.model.SpeechTextFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SpeechRequestChunkerTest {
    @Test fun everyChunkRetainsItsTypedOptions() {
        val request = TTSRequest("Hello world. ".repeat(80), delivery = "warm", speed = 1.1f)
        val chunks = splitSpeechRequest(TTSProviderSetting.OpenAI(), request)
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.request.delivery == "warm" && it.request.speed == 1.1f && it.request.text == it.text })
    }
    @Test fun mimoOverallStyleSurvivesAllChunks() {
        for (prefix in listOf("(温柔 磁性)", "（温柔，磁性）", "(唱歌)")) {
            val chunks = splitSpeechRequest(TTSProviderSetting.MiMo(), TTSRequest(prefix + "你好，这是需要连续朗读的内容。".repeat(40), textFormat = SpeechTextFormat.PROVIDER_MARKUP))
            assertTrue(chunks.size > 2)
            assertTrue(chunks.all { it.text.startsWith(prefix) })
            assertTrue(chunks.all { it.text.length <= 160 })
        }
    }
    @Test fun inlineEventsAreNotRepeatedAtEveryChunk() {
        val chunks = splitSpeechRequest(TTSProviderSetting.MiMo(), TTSRequest("[叹气]" + "文字".repeat(400)))
        assertEquals(1, chunks.count { "[叹气]" in it.text })
    }
    @Test fun plainParenthesesAreNotTreatedAsPersistentDirections() {
        val chunks = splitSpeechRequest(TTSProviderSetting.MiMo(), TTSRequest("(ordinary aside)" + " words".repeat(100)))
        assertEquals(1, chunks.count { "(ordinary aside)" in it.text })
    }
    @Test(expected = IllegalArgumentException::class) fun oversizeAtomicControlIsRejectedBeforeAnyRequest() {
        splitSpeechRequest(TTSProviderSetting.Groq(), TTSRequest("[" + "x".repeat(210) + "]hello", textFormat = SpeechTextFormat.PROVIDER_MARKUP))
    }
    @Test fun groqReservesBudgetForCompiledDirections() {
        val setting = TTSProviderSetting.Groq()
        val chunks = splitSpeechRequest(setting, TTSRequest("x".repeat(601), delivery = "a".repeat(60)))
        val bodies = chunks.map { buildGroqSpeechRequest(setting, it.request) }
        assertTrue(bodies.all { it.getValue("input").jsonPrimitive.content.length <= 200 })
        assertEquals("x".repeat(601), chunks.joinToString("") { it.text })
    }
    @Test fun fullWidthStylesWithPunctuationAreAtomic() {
        val tag = "（温柔，磁性）"
        val chunks = TextChunker(12).split("这是长段内容的开头" + tag + "后续文字".repeat(8))
        assertEquals(1, chunks.count { tag in it.text })
        assertTrue(chunks.none { '（' in it.text && '）' !in it.text })
    }
    @Test fun xaiWrappedDeliveryIsClosedAndReopenedAcrossRequests() {
        val chunks = splitSpeechRequest(TTSProviderSetting.XAI(), TTSRequest("<whisper>" + "hello ".repeat(70) + "</whisper>", textFormat = SpeechTextFormat.PROVIDER_MARKUP))
        assertTrue(chunks.size > 2)
        assertTrue(chunks.all { it.text.startsWith("<whisper>") && it.text.endsWith("</whisper>") })
        assertTrue(chunks.all { it.text.length <= 200 })
    }
    @Test(expected = IllegalArgumentException::class) fun unbalancedWrappingIsRejectedBeforePlayback() {
        splitSpeechRequest(TTSProviderSetting.XAI(), TTSRequest("<whisper>hello", textFormat = SpeechTextFormat.PROVIDER_MARKUP))
    }
}
