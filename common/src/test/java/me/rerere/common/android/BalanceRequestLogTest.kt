package me.rerere.common.android

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BalanceRequestLogTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun balance(time: Long) = LogEntry.RequestLog(timestamp = time, tag = "HTTP", method = "GET",
        url = "https://relay.test/mount/api/balance", balance = BalanceLogContext("https://relay.test/mount/v1", "Group A"))

    @Test fun `base grouping ignores names credentials protocol suffixes and normalizes default ports`() {
        val expected = "https://relay.test/mount"
        for (url in listOf("https://RELAY.test:443/mount/v1/", "https://relay.test/mount/v1beta",
            "https://user:secret@relay.test/mount/v1beta/openai?key=secret#frag", "https://relay.test/mount")) {
            assertEquals(expected, normalizeBalanceLogBaseUrl(url))
        }
        assertNotEquals(expected, normalizeBalanceLogBaseUrl("https://relay.test/other/v1"))
        assertNotEquals(expected, normalizeBalanceLogBaseUrl("https://relay.test:8443/mount/v1"))
        assertEquals("http://[::1]:8080", normalizeBalanceLogBaseUrl("http://[::1]:8080/v1"))
        val a = balance(0)
        val b = a.copy(balance = a.balance!!.copy(provider = "Different group", baseUrl = "https://relay.test/mount/v1beta"))
        assertEquals(a.balanceLogBaseUrl(), b.balanceLogBaseUrl())
    }

    @Test fun `legacy known GET routes and old provider balance logs are recognized without guessing chat or status`() {
        assertTrue(LogEntry.RequestLog(tag = "HTTP", method = "GET", url = "https://relay.test/api/usage/token/?key=x").isBalanceRequest())
        assertTrue(LogEntry.ProviderRequestLog(provider = "p", model = "", channel = "API", operation = "BALANCE").isBalanceRequest())
        for (url in listOf("https://relay.test/api/status", "https://relay.test/v1/models", "https://relay.test/v1/chat/completions")) {
            assertFalse(LogEntry.RequestLog(tag = "HTTP", method = "GET", url = url).isBalanceRequest())
        }
        assertFalse(LogEntry.RequestLog(tag = "HTTP", method = "POST", url = "https://relay.test/credits").isBalanceRequest())
        assertTrue(balance(0).copy(method = "POST", url = "https://relay.test/custom").isBalanceRequest())
    }

    @Test fun `36 hour retention expires exact timestamp and detail updates cannot extend it`() {
        var now = 1_000_000_000L
        val entry = balance(now)
        val folder = temporary.newFolder()
        val unrelated = File(folder, "notes.txt").apply { writeText("keep") }
        val store = RequestLogStore(folder, clock = { now })
        store.save(entry)
        now += BALANCE_LOG_RETENTION_MILLIS - 1
        store.save(entry.copy(responseBody = "late response"))
        assertEquals(1, store.summaries().size)
        now++
        assertNull(store.detail(entry.id))
        assertTrue(store.summaries().isEmpty())
        assertFalse(File(folder, "${entry.id}.json").exists())
        assertFalse(File(folder, "${entry.id}.index").exists())
        store.save(entry.copy(responseBody = "must not resurrect"))
        assertTrue(RequestLogStore(folder, clock = { now }).read().isEmpty())
        assertEquals("keep", unrelated.readText())
    }

    @Test fun `expired balances are deleted on reopen even if the file timestamp is new while other requests remain`() {
        val now = 1_000_000_000L
        val folder = temporary.newFolder()
        val expired = balance(now - BALANCE_LOG_RETENTION_MILLIS)
        val ordinary = LogEntry.RequestLog(timestamp = expired.timestamp, tag = "HTTP", url = "https://relay.test/v1/models", method = "GET")
        val store = RequestLogStore(folder, clock = { expired.timestamp })
        store.save(expired); store.save(ordinary)
        assertTrue(File(folder, "${expired.id}.json").setLastModified(now))
        assertEquals(listOf(ordinary), RequestLogStore(folder, clock = { now }).read())
        assertFalse(File(folder, "${expired.id}.json").exists())
    }

    @Test fun `balance metadata survives indices and serialization without leaking URL credentials`() {
        val original = balance(System.currentTimeMillis()).copy(balance = BalanceLogContext("https://u:secret@relay.test/v1?key=secret#private", "Group"))
        val safe = original.sanitized() as LogEntry.RequestLog
        val json = Json.encodeToString<LogEntry>(safe)
        assertFalse(json.contains("secret")); assertFalse(json.contains("private"))
        val folder = temporary.newFolder()
        RequestLogStore(folder).save(safe)
        assertEquals(safe.balance, (RequestLogStore(folder).summaries().single() as LogEntry.RequestLog).balance)
        assertEquals("https://relay.test", safe.balanceLogBaseUrl())
    }

    @Test fun `mismatched expired record identity cannot delete another valid entry`() {
        val now = 1_000_000_000L
        val folder = temporary.newFolder()
        val live = balance(now)
        RequestLogStore(folder, clock = { now }).save(live)
        val bad = File(folder, "${kotlin.uuid.Uuid.random()}.json")
        bad.writeText(Json.encodeToString<LogEntry>(live.copy(timestamp = now - BALANCE_LOG_RETENTION_MILLIS)))
        assertEquals(listOf(live), RequestLogStore(folder, clock = { now }).read())
        assertTrue(File(folder, "${live.id}.json").exists())
    }
}
