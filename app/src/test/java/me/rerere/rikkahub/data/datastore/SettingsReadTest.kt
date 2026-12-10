package me.rerere.rikkahub.data.datastore

import androidx.datastore.core.CorruptionException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class SettingsReadTest {
    @Test fun `transient IO retries and only publishes successfully loaded settings`() = runBlocking {
        var reads = 0
        val values = flow {
            if (++reads < 3) throw IOException("temporary read failure")
            emit("saved configuration")
        }.retrySettingsRead().toList()
        assertEquals(3, reads)
        assertEquals(listOf("saved configuration"), values)
    }

    @Test fun `persistent IO never publishes an empty default configuration`() = runBlocking {
        var reads = 0
        val published = mutableListOf<String>()
        val failure = runCatching {
            flow<String> { reads++; throw IOException("unavailable") }
                .retrySettingsRead().toList(published)
        }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(4, reads)
        assertTrue(published.isEmpty())
    }

    @Test fun `corruption is not retried as temporary IO`() = runBlocking {
        var reads = 0
        val failure = runCatching {
            flow<String> { reads++; throw CorruptionException("bad bytes") }.retrySettingsRead().toList()
        }.exceptionOrNull()
        assertTrue(failure is CorruptionException)
        assertEquals(1, reads)
    }
}
