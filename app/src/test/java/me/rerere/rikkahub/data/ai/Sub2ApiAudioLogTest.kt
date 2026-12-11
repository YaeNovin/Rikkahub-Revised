package me.rerere.rikkahub.data.ai

import org.junit.Assert.*
import org.junit.Test

class Sub2ApiAudioLogTest {
    @Test fun `chat and responses file payloads are redacted in request logs`() {
        val payload = "data:audio/wav;base64,UklGRnByaXZhdGUtYXVkaW8="
        for (body in listOf("""{"messages":[{"role":"user","content":[{"type":"file","file":{"filename":"audio.wav","file_data":"$payload"}}]}]}""",
            """{"input":[{"role":"user","content":[{"type":"input_file","filename":"audio.wav","file_data":"$payload"}]}]}""")) {
            val sanitized = sanitizeRequestBody(body)
            assertFalse(sanitized.contains("UklGRnByaXZhdGUtYXVkaW8="))
            assertFalse(sanitized.contains(payload))
        }
    }
}
