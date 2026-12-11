package me.rerere.search

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.common.android.BalanceLogContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.After
import java.util.concurrent.atomic.AtomicInteger

class SearchAccountServiceTest {
    private val clients = mutableListOf<OkHttpClient>()
    @After fun closeClients() {
        clients.forEach { it.dispatcher.executorService.shutdownNow(); it.connectionPool.evictAll() }
    }
    private fun parse(provider: SearchAccountProvider, value: String) = parseSearchAccount(provider, Json.parseToJsonElement(value).jsonObject)
    private fun connection(provider: SearchAccountProvider = SearchAccountProvider.LINKUP, key: String = "synthetic-key") =
        SearchAccountConnection(provider, key)
    private fun client(status: Int = 200, body: String = """{"balance":12.345}""", check: (okhttp3.Request) -> Unit = {}) =
        OkHttpClient.Builder().addInterceptor { chain ->
            check(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("Fixture")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build().also { clients += it }

    @Test fun `tavily keeps account key and paygo scopes separate with credits as their unit`() {
        val result = parse(SearchAccountProvider.TAVILY, """{
            "key":{"usage":150,"limit":1000},
            "account":{"plan_usage":500,"plan_limit":15000,"paygo_usage":25,"paygo_limit":100}}
        """)
        assertEquals("14500 credits", result.first().value)
        assertEquals("150 credits / 1000 credits", result[2].value)
        assertEquals("25 credits", result[3].value)
        assertTrue(result.none { it.value.contains("USD") || it.value.contains("CNY") })
    }

    @Test fun `tavily unlimited key and missing account limits do not imply unlimited account credit`() {
        val result = parse(SearchAccountProvider.TAVILY,
            """{"key":{"usage":7,"limit":null},"account":{"plan_usage":9,"plan_limit":null,"paygo_usage":null}}""")
        assertEquals(2, result.size)
        assertTrue(result.first().value.endsWith("未返回上限"))
        assertTrue(result.last().value.endsWith("未设密钥上限（仍受账户额度约束）"))
        assertTrue(result.none { it.label.contains("剩余") })
    }

    @Test fun `deepseek displays all currency wallets including an unavailable account`() {
        val result = parse(SearchAccountProvider.DEEPSEEK,
            """{"is_available":false,"balance_infos":[{"currency":"CNY","total_balance":"10.20"},{"currency":"USD","total_balance":"0.00"}]}""")
        assertEquals(listOf("10.2 CNY", "0 USD", "当前不可用于 API 调用"), result.map { it.value })
    }

    @Test fun `firecrawl team credits are not reduced to plan credits or converted to currency`() {
        val result = parse(SearchAccountProvider.FIRECRAWL,
            """{"success":true,"data":{"remainingCredits":1200,"planCredits":1000}}""")
        assertEquals(listOf("1200 credits", "1000 credits"), result.map { it.value })
    }

    @Test fun `bocha reports yuan and linkup reports credits using exact decimals`() {
        assertEquals("10820856.78 CNY", parse(SearchAccountProvider.BOCHA,
            """{"success":true,"code":"200","data":{"remaining":10820856.78}}""").single().value)
        assertEquals("0.123456789 credits", parse(SearchAccountProvider.LINKUP, """{"balance":0.123456789}""").single().value)
    }

    @Test fun `missing malformed business error and excessive numbers never become a zero balance`() {
        for (body in listOf("{}", """{"balance":null}""", """{"balance":"NaN"}""", """{"balance":"1e999"}""",
            """{"balance":10,"error":{"message":"credential-reflection"}}""", """{"balance":10,"success":false}""")) {
            assertThrows(Exception::class.java) { parse(SearchAccountProvider.LINKUP, body) }
        }
        assertThrows(Exception::class.java) { parse(SearchAccountProvider.DEEPSEEK,
            """{"balance_infos":[{"currency":"<bad>","total_balance":"0"}]}""") }
        assertThrows(Exception::class.java) { parse(SearchAccountProvider.DEEPSEEK, """{"balance_infos":[]}""") }
    }

    @Test fun `all documented providers bind the exact endpoint bearer credential and local balance tag`() = runBlocking {
        for (provider in SearchAccountProvider.entries) {
            val body = when (provider) {
                SearchAccountProvider.TAVILY -> """{"key":{"usage":1,"limit":10}}"""
                SearchAccountProvider.DEEPSEEK -> """{"balance_infos":[{"currency":"USD","total_balance":"1"}]}"""
                SearchAccountProvider.LINKUP -> """{"balance":10}"""
                SearchAccountProvider.FIRECRAWL -> """{"success":true,"data":{"remainingCredits":10}}"""
                SearchAccountProvider.BOCHA -> """{"success":true,"data":{"remaining":10}}"""
            }
            val service = SearchAccountService(client(body = body) { request ->
                assertEquals(provider.baseUrl + provider.path, request.url.toString())
                assertEquals("GET", request.method)
                assertEquals("Bearer synthetic-key", request.header("Authorization"))
                assertNull(request.url.query)
                assertNull(request.body)
                assertEquals(provider.baseUrl, request.tag(BalanceLogContext::class.java)?.baseUrl)
                assertTrue(request.headers.names().none { it.contains("balance", true) })
            })
            assertTrue(service.query(connection(provider)) is SearchAccountResult.Success)
        }
    }

    @Test fun `queries are cached per provider and credential with a minimum manual refresh interval`() = runBlocking {
        var now = 0L
        val calls = AtomicInteger()
        val service = SearchAccountService(client { calls.incrementAndGet() }, clock = { now })
        val first = connection()
        assertNull(service.cached(first))
        assertEquals(0, calls.get())
        service.query(first)
        service.query(connection())
        service.query(first, refresh = true)
        assertEquals(1, calls.get())
        now = SearchAccountService.MIN_REFRESH_MILLIS
        service.query(first, refresh = true)
        assertEquals(2, calls.get())
        service.query(connection(key = "second-key"))
        assertEquals(3, calls.get())
        now += SearchAccountService.CACHE_MILLIS + 1
        assertNull(service.cached(first))
        service.query(first)
        assertEquals(4, calls.get())
    }

    @Test fun `concurrent account queries share one request`() = runBlocking {
        val calls = AtomicInteger()
        val service = SearchAccountService(client { calls.incrementAndGet(); Thread.sleep(20) })
        val results = List(12) { async { service.query(connection()) } }.awaitAll()
        assertTrue(results.all { it is SearchAccountResult.Success })
        assertEquals(1, calls.get())
    }

    @Test fun `auth rate limit endpoint and server failures are distinct and redact reflected responses`() = runBlocking {
        for ((status, error) in mapOf(401 to SearchAccountError.AUTH, 403 to SearchAccountError.AUTH,
            402 to SearchAccountError.EXHAUSTED, 429 to SearchAccountError.RATE_LIMIT,
            404 to SearchAccountError.UNAVAILABLE, 302 to SearchAccountError.UNAVAILABLE, 503 to SearchAccountError.SERVER)) {
            val result = SearchAccountService(client(status, "reflected synthetic-key")).query(connection())
            assertEquals(SearchAccountResult.Failure(error, status), result)
            assertFalse(result.toString().contains("synthetic-key"))
        }
    }

    @Test fun `redirects are disabled and malformed responses are a response failure`() = runBlocking {
        val result = SearchAccountService(client(body = "<html>synthetic-key</html>")).query(connection())
        assertEquals(SearchAccountResult.Failure(SearchAccountError.RESPONSE), result)
        val large = SearchAccountService(client(body = "x".repeat(256 * 1024 + 1))).query(connection())
        assertEquals(SearchAccountResult.Failure(SearchAccountError.RESPONSE), large)
    }

    @Test fun `unexpected request failures cannot expose credentials or crash the account view`() = runBlocking {
        val service = SearchAccountService(client { throw IllegalArgumentException("reflected synthetic-key") })
        val result = service.query(connection())
        assertEquals(SearchAccountResult.Failure(SearchAccountError.NETWORK), result)
        assertFalse(result.toString().contains("synthetic-key"))
    }

    @Test fun `multi-key options expose stable per-key connections without rotating or printing credentials`() {
        val connections = SearchServiceOptions.TavilyOptions(apiKey = "first-key, second-key\nfirst-key").searchAccountConnections()
        assertEquals(2, connections.size)
        assertEquals(listOf("first-key", "second-key"), connections.map { it.apiKey })
        assertNotEquals(connections[0].identity, connections[1].identity)
        assertFalse(connections.toString().contains("first-key"))
        assertFalse(connections[0].identity.contains("first-key"))
        assertNotEquals(connections[0].identity, connection(SearchAccountProvider.BOCHA, "first-key").identity)
        assertEquals(0, SearchServiceOptions.TavilyOptions().searchAccountConnections().size)
    }

    @Test fun `unsupported and management-only providers are not probed`() {
        val options = listOf(SearchServiceOptions.AnySearchOptions(apiKey = "key"),
            SearchServiceOptions.ExaOptions(apiKey = "key"), SearchServiceOptions.JinaOptions(apiKey = "key"),
            SearchServiceOptions.GrokOptions(apiKey = "key"), SearchServiceOptions.VolcengineOptions(apiKey = "key"))
        options.forEach { assertTrue(it.searchAccountConnections().isEmpty()); assertNotNull(it.searchAccountNotice()) }
        assertNull(SearchServiceOptions.BingLocalOptions().searchAccountNotice())
        assertNull(SearchServiceOptions.CustomOptions(apiKey = "key").searchAccountProvider())
    }

    @Test fun `rate limit retry after is honored and cannot overflow`() = runBlocking {
        var now = 0L
        val calls = AtomicInteger()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(429).message("Fixture")
                .header("Retry-After", "600").body("{}".toResponseBody()).build()
        }.build().also { clients += it }
        val service = SearchAccountService(http, clock = { now })
        service.query(connection())
        now = 60000
        service.query(connection(), refresh = true)
        assertEquals(1, calls.get())
        now = 600000
        service.query(connection(), refresh = true)
        assertEquals(2, calls.get())
        assertEquals(60000L, searchAccountRetryDelay("invalid"))
        assertEquals(60000L, searchAccountRetryDelay("-1"))
        assertTrue(searchAccountRetryDelay(Long.MAX_VALUE.toString()) > 0)
        assertEquals(120000L, searchAccountRetryDelay("Thu, 01 Jan 1970 00:02:00 GMT", wallTime = 0))
    }
}
