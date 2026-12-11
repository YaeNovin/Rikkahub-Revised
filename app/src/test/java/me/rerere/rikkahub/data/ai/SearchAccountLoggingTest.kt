package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.runBlocking
import me.rerere.common.android.Logging
import me.rerere.common.android.isBalanceRequest
import me.rerere.common.android.isExpiredBalanceLog
import me.rerere.common.android.BALANCE_LOG_RETENTION_MILLIS
import me.rerere.search.SearchAccountResult
import me.rerere.search.SearchAccountService
import me.rerere.search.SearchServiceOptions
import me.rerere.search.searchAccountConnections
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class SearchAccountLoggingTest {
    @Test fun `search account requests use balance logs and the same 36 hour retention without leaking credentials`() = runBlocking {
        Logging.clear()
        Logging.setRequestLoggingEnabled(false)
        val client = OkHttpClient.Builder().addInterceptor(RequestLoggingInterceptor()).addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Fixture")
                .body("""{"balance":75}""".toResponseBody()).build()
        }.build()
        try {
            val connection = SearchServiceOptions.LinkUpOptions(apiKey = "account-fixture-secret").searchAccountConnections().single()
            assertTrue(SearchAccountService(client).query(connection) is SearchAccountResult.Success)
            val log = Logging.getRequestLogs().single()
            assertTrue(log.isBalanceRequest())
            assertEquals("https://api.linkup.so", log.balance?.baseUrl)
            assertEquals("Linkup 搜索服务", log.balance?.provider)
            assertFalse(log.toString().contains("account-fixture-secret"))
            assertNull(log.requestBody); assertNull(log.responseBody)
            assertTrue(log.requestHeaders.isEmpty())
            assertFalse(log.isExpiredBalanceLog(log.timestamp + BALANCE_LOG_RETENTION_MILLIS - 1))
            assertTrue(log.isExpiredBalanceLog(log.timestamp + BALANCE_LOG_RETENTION_MILLIS))
        } finally {
            Logging.clear()
            client.dispatcher.executorService.shutdownNow()
            client.connectionPool.evictAll()
        }
    }
}
