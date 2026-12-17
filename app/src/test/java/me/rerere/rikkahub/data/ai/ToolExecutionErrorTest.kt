package me.rerere.rikkahub.data.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolExecutionErrorTest {
    @Test
    fun `illegal state becomes compact structured error without stack trace`() {
        val result = toolExecutionError(
            "search_web",
            IllegalStateException("functionResponse id must refer to one matching functionCall"),
        )

        assertTrue(result.contains("\"code\":\"invalid_state\""))
        assertTrue(result.contains("functionResponse id must refer"))
        assertFalse(result.contains("stackTrace"))
        assertFalse(result.contains("at me."))
    }

    @Test
    fun `network failure is marked retryable`() {
        val result = toolExecutionError("search_web", java.io.IOException("connection reset"))

        assertTrue(result.contains("\"code\":\"network_error\""))
        assertTrue(result.contains("\"retryable\":true"))
    }

    @Test
    fun `provider client errors are not reported as illegal state`() {
        val result = toolExecutionError("search_web", IllegalStateException("request failed #404"))

        assertTrue(result.contains("\"code\":\"provider_error\""))
        assertTrue(result.contains("\"retryable\":false"))
    }

    @Test
    fun `provider status wording maps rate limits and server failures`() {
        val rateLimit = toolExecutionError("search_web", IllegalStateException("Brave search failed with code 429: Too Many Requests"))
        val upstream = toolExecutionError("search_web", IllegalStateException("SearXNG request failed with status 503"))

        assertTrue(rateLimit.contains("\"code\":\"rate_limited\""))
        assertTrue(rateLimit.contains("\"retryable\":true"))
        assertTrue(upstream.contains("\"code\":\"upstream_error\""))
        assertTrue(upstream.contains("\"retryable\":true"))
    }
}
