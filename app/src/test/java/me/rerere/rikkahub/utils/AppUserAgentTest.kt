package me.rerere.rikkahub.utils

import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class AppUserAgentTest {
    @Test fun `default application identity uses Revised and retains test build suffix`() {
        for (version in listOf("3.0.0", "3.0.0-dev-20261211-debug")) {
            val request = Request.Builder().url("https://fixture.test").build().withDefaultRevisedUserAgent(version)
            assertEquals("Rikkahub-Revised/$version", request.header("User-Agent"))
            assertEquals(listOf("Rikkahub-Revised/$version"), request.headers.values("User-Agent"))
        }
    }

    @Test fun `explicit provider identity is preserved and applying defaults twice does not duplicate it`() {
        val custom = Request.Builder().url("https://fixture.test").header("user-agent", "custom-provider/1").build()
        assertSame(custom, custom.withDefaultRevisedUserAgent("3.0.0"))
        val request = Request.Builder().url("https://fixture.test").build().withDefaultRevisedUserAgent("3.0.0")
        assertSame(request, request.withDefaultRevisedUserAgent("3.0.0"))
    }
}
