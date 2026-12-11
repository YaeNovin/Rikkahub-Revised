package me.rerere.ai.provider

import kotlinx.coroutines.runBlocking
import me.rerere.common.android.BalanceLogContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class BalanceQueryLoggingTest {
    private fun client(handler: (Request) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val (code, body) = handler(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test fun `custom balance works on all chat protocols and tags original provider rather than console URL`() = runBlocking {
        val option = BalanceOption(enabled = true, queryType = BalanceQueryType.CUSTOM,
            baseUrl = "https://console.test/api", apiKey = "query-key", apiPath = "/balance", resultPath = "amount")
        val providers = listOf<ProviderSetting>(
            ProviderSetting.OpenAI(baseUrl = "https://relay.test/mount/v1", balanceOption = option, name = "OpenAI group"),
            ProviderSetting.Google(baseUrl = "https://relay.test/mount/v1beta", balanceOption = option, name = "Google group"),
            ProviderSetting.Claude(baseUrl = "https://relay.test/mount/v1", balanceOption = option, name = "Claude group"),
        )
        val requests = mutableListOf<Request>()
        val client = client { request -> requests += request; 200 to """{"amount":12.5}""" }
        try {
            for (setting in providers) assertEquals("12.5", BalanceQueryService(client).query(setting))
            assertEquals(3, requests.size)
            for (request in requests) {
                val context = requireNotNull(request.tag(BalanceLogContext::class.java))
                assertEquals("https://relay.test/mount", context.baseUrl)
                assertFalse(context.toString().contains("query-key"))
                assertEquals("console.test", request.url.host)
                assertEquals("Bearer query-key", request.header("Authorization"))
                assertFalse(request.headers.names().any { it.contains("balance", true) })
            }
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `automatic detection and read only fallback inherit balance context for every request`() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = client { request ->
            requests += request
            when {
                request.url.encodedPath.endsWith("billing/subscription") -> 200 to """{"object":"billing_subscription","hard_limit_usd":10}"""
                request.url.encodedPath.endsWith("billing/usage") -> 200 to """{"object":"list","total_usage":100}"""
                else -> 404 to "{}"
            }
        }
        try {
            val provider = ProviderSetting.Google(baseUrl = "https://relay.test/mount/v1beta", apiKey = "fixture",
                balanceOption = BalanceOption(enabled = true))
            assertTrue(BalanceQueryService(client).query(provider).endsWith("9"))
            assertTrue(requests.size > 3)
            assertTrue(requests.all { it.tag(BalanceLogContext::class.java)?.baseUrl == "https://relay.test/mount" })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `gateway detection for model traffic does not get classified as balance`() = runBlocking {
        val client = client { request -> assertNull(request.tag(BalanceLogContext::class.java)); 404 to "{}" }
        try {
            assertEquals(GatewayType.GENERIC, Sub2ApiGateway(client).resolve(
                ProviderSetting.OpenAI(baseUrl = "https://relay.test/v1", apiKey = "fixture")))
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }
}
