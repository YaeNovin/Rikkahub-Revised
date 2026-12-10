package me.rerere.oauth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds

class OAuthLoopbackCallbackServerTest {
    private val httpClient = OkHttpClient()

    @Test fun `parallel sessions are isolated and consumed callbacks cannot be replayed`() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        val first = server.openSession("first-state")
        val second = server.openSession("second-state")
        try {
            assertEquals(first.redirectUri, second.redirectUri)
            execute("${second.redirectUri}?code=second-code&state=second-state").use { assertEquals(200, it.code) }
            assertEquals("second-code", second.awaitCallback(2.seconds)?.code)
            execute("${second.redirectUri}?code=replay&state=second-state").use { assertEquals(409, it.code) }
            assertNull(first.awaitCallback(25.milliseconds))
            first.close()
            execute("${second.redirectUri}?code=late-code&state=first-state").use { assertEquals(400, it.code) }
            assertEquals("second-code", second.awaitCallback(2.seconds)?.code)
        } finally { first.close(); second.close() }
    }

    @Test fun `missing code does not consume state and a provider denial is delivered`() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        val session = server.openSession("error-state")
        try {
            execute("${session.redirectUri}?state=error-state").use { assertEquals(400, it.code) }
            execute("${session.redirectUri}?error=access_denied&state=error-state").use { assertEquals(200, it.code) }
            val result = session.awaitCallback(2.seconds)
            assertEquals("access_denied", result?.error)
            assertNull(result?.code)
        } finally { session.close() }
    }

    @Test
    fun `callback is delivered only to matching state`() = runBlocking {
        val server = OAuthLoopbackCallbackServer()
        val session = server.openSession("expected-state")
        try {
            assertTrue(session.redirectUri.startsWith("http://localhost:"))
            execute("${session.redirectUri}?code=wrong-code&state=wrong-state").use { response ->
                assertEquals(400, response.code)
            }

            val callbackAndClose = async(Dispatchers.IO) {
                session.awaitCallback(2.seconds).also { session.close() }
            }
            withContext(Dispatchers.IO) {
                execute("${session.redirectUri}?code=auth-code&state=expected-state").use { response ->
                    assertEquals(200, response.code)
                    assertTrue(response.body.string().contains("Authorization complete"))
                }
            }

            val callback = callbackAndClose.await()
            assertEquals("auth-code", callback?.code)
            assertEquals("expected-state", callback?.state)
            assertFalse(callback?.error != null)
        } finally {
            session.close()
        }
    }

    private fun execute(url: String) = httpClient.newCall(
        Request.Builder()
            .url(url)
            .build()
    ).execute()
}
