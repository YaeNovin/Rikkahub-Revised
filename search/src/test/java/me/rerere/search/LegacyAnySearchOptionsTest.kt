package me.rerere.search

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class LegacyAnySearchOptionsTest {
    @Test fun `old settings stay decodable but REST is no longer offered or dispatched`() {
        val options = SearchServiceOptions.AnySearchOptions(apiKey = "synthetic", zone = "cn", language = "zh-CN")
        val encoded = Json.encodeToString(SearchServiceOptions.serializer(), options)
        assertEquals(options, Json.decodeFromString(SearchServiceOptions.serializer(), encoded))
        assertFalse(SearchServiceOptions.AnySearchOptions::class in SearchServiceOptions.TYPES)
        assertFalse(options.toString().contains("synthetic"))
        assertThrows(IllegalStateException::class.java) { SearchService.getService(options) }
    }

    @Test fun `search timeouts stay independent from model streaming`() {
        SearchService.init(OkHttpClient.Builder().readTimeout(10, TimeUnit.MINUTES).build())
        assertEquals(45_000, SearchService.httpClient.readTimeoutMillis)
        assertEquals(60_000, SearchService.httpClient.callTimeoutMillis)
    }

    @Test fun `DeepSeek registration remains available`() {
        val options = SearchServiceOptions.DeepSeekOptions(apiKey = "key", needContent = true)
        assertSame(DeepSeekSearchService, SearchService.getService(options))
        assertEquals(options, Json.decodeFromString(SearchServiceOptions.serializer(), Json.encodeToString(SearchServiceOptions.serializer(), options)))
    }
}
