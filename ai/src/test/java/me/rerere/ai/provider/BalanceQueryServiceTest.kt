package me.rerere.ai.provider

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class BalanceQueryServiceTest {
    private fun client(block: (Request) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val (code, body) = block(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun `official detection uses host boundaries and never path keywords`() {
        assertEquals(BalanceQueryType.MIMO, detectBalanceQueryType("api.xiaomimimo.com"))
        assertEquals(BalanceQueryType.STEPFUN, detectBalanceQueryType("API.STEPFUN.COM."))
        assertNull(detectBalanceQueryType("api.deepseek.com.evil.test"))
        assertNull(detectBalanceQueryType("proxy.test"))
    }

    @Test fun `official templates request the documented paths and normalize exact amounts`() = runBlocking {
        data class Case(val host: String, val path: String, val body: String, val expected: String)
        val cases = listOf(
            Case("api.deepseek.com", "/user/balance", """{"is_available":false,"balance_infos":[{"currency":"CNY","total_balance":"0.00"},{"currency":"USD","total_balance":"12.34"}]}""", "12.34 USD"),
            Case("api.siliconflow.cn", "/v1/user/info", """{"code":20000,"data":{"totalBalance":"2.5"}}""", "2.5 CNY"),
            Case("openrouter.ai", "/api/v1/credits", """{"data":{"total_credits":"10","total_usage":"12.34"}}""", "-2.34 USD"),
            Case("api.stepfun.com", "/v1/accounts", """{"balance":"2.5"}""", "2.5 CNY"),
            Case("api.novita.ai", "/v3/user/balance", """{"availableBalance":"255000"}""", "25.5 USD"),
            Case("api.xiaomimimo.com", "/v1/platform/balance", """{"is_available":false,"balance_infos":[{"currency":"CNY","total_available":"12.34","frozen_balance":"2.34"}]}""", "10 CNY"),
            Case("api.moonshot.cn", "/v1/users/me/balance", """{"data":{"available_balance":0}}""", "0 CNY"),
        )
        for (case in cases) {
            val client = client { request ->
                assertEquals(case.path, request.url.encodedPath)
                assertEquals(case.host, request.url.host)
                assertEquals("Bearer fixture", request.header("Authorization"))
                200 to case.body
            }
            try {
                for (setting in listOf<ProviderSetting>(ProviderSetting.OpenAI(baseUrl = "https://${case.host}/v1", apiKey = "fixture"),
                    ProviderSetting.Google(baseUrl = "https://${case.host}/v1beta", apiKey = "fixture"),
                    ProviderSetting.Claude(baseUrl = "https://${case.host}/v1", apiKey = "fixture"))) {
                    assertEquals(case.expected, BalanceQueryService(client).query(setting))
                }
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
    }

    @Test fun `existing official presets migrate by interpretation and user overrides stay authoritative`() = runBlocking {
        val paths = mutableListOf<String>()
        val client = client { request -> paths += request.url.encodedPath; 200 to """{"balance_infos":[{"currency":"USD","total_balance":5}],"custom":7}""" }
        try {
            val service = BalanceQueryService(client)
            val setting = ProviderSetting.OpenAI(baseUrl = "https://api.deepseek.com/v1", apiKey = "fixture",
                balanceOption = BalanceOption(apiPath = "/user/balance", resultPath = "balance_infos[0].total_balance"))
            assertEquals("5 USD", service.query(setting))
            assertEquals("7", service.query(setting.copy(balanceOption = setting.balanceOption.copy(queryType = BalanceQueryType.CUSTOM, apiPath = "/mine", resultPath = "custom"))))
            assertEquals(listOf("/user/balance", "/v1/mine"), paths)
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `custom POST supports credential overrides headers escaped JSON and arithmetic on every protocol`() = runBlocking {
        val client = client { request ->
            assertEquals("query.test", request.url.host)
            assertEquals("/api/balance", request.url.encodedPath)
            assertEquals("POST", request.method)
            assertNull(request.header("Authorization"))
            assertEquals("query-key", request.header("x-api-key"))
            val buffer = Buffer(); request.body!!.writeTo(buffer)
            assertEquals("quoted\"token", obj(buffer.readUtf8())["credential"]!!.jsonPrimitive.content)
            200 to """{"data":{"total":25,"used":3.5}}"""
        }
        try {
            val option = BalanceOption(queryType = BalanceQueryType.CUSTOM, baseUrl = "https://query.test/api", apiKey = "query-key", accessToken = "quoted\"token",
                method = "POST", apiPath = "/balance", resultPath = "data.total - data.used", unit = "USD",
                headers = listOf(CustomHeader("Authorization", ""), CustomHeader("x-api-key", "{{apiKey}}")), requestBody = """{"credential":"{{accessToken}}"}""")
            for (setting in listOf<ProviderSetting>(ProviderSetting.OpenAI(apiKey = "chat-key", balanceOption = option),
                ProviderSetting.Google(apiKey = "chat-key", balanceOption = option), ProviderSetting.Claude(apiKey = "chat-key", balanceOption = option))) {
                assertEquals("21.5 USD", BalanceQueryService(client).query(setting))
                assertEquals("chat-key", setting.gatewayApiKey())
            }
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `account template uses dashboard token user id and raw quota`() = runBlocking {
        val client = client { request ->
            assertEquals("/mount/api/user/self", request.url.encodedPath)
            assertEquals("Bearer dashboard-token", request.header("Authorization"))
            assertEquals("42", request.header("New-Api-User"))
            200 to """{"success":true,"data":{"quota":250000}}"""
        }
        try {
            val setting = ProviderSetting.Google(apiKey = "inference-key", baseUrl = "https://query.test/mount/v1beta",
                balanceOption = BalanceOption(queryType = BalanceQueryType.NEWAPI_ACCOUNT, accessToken = "dashboard-token", userId = "42"))
            assertEquals("账户剩余 250000 quota", BalanceQueryService(client).query(setting))
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `unknown older gateway recovers through read only quota endpoint and billing`() = runBlocking {
        val paths = mutableListOf<String>()
        val client = client { request ->
            paths += request.url.encodedPath
            when {
                request.url.encodedPath.endsWith("billing/subscription") -> 200 to """{"object":"billing_subscription","hard_limit_usd":10}"""
                request.url.encodedPath.endsWith("billing/usage") -> 200 to """{"object":"list","total_usage":125}"""
                else -> 404 to "{}"
            }
        }
        try {
            val result = BalanceQueryService(client).query(ProviderSetting.Google(baseUrl = "https://query.test/mount/v1beta", apiKey = "fixture"))
            assertTrue(result.endsWith("8.75"))
            assertTrue("/mount/api/usage/token/" in paths)
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `auth rate limit business errors missing data and malformed JSON never become zero or trigger guessing`() = runBlocking {
        for ((code, body) in listOf(401 to "{}",429 to "{}",200 to """{"success":false}""",200 to "{}",200 to "not-json-secret")) {
            var count = 0
            val client = client { count++; code to body }
            try {
                try { BalanceQueryService(client).query(ProviderSetting.Google(baseUrl = "https://api.stepfun.com/v1", apiKey = "fixture")); fail() }
                catch (error: Exception) {
                    if (code != 200) assertEquals(code, error.providerStatusCode())
                    assertFalse(error.message.orEmpty().contains("not-json-secret"))
                }
                assertEquals(1, count)
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
    }

    @Test fun `query URLs enforce explicit origin and old settings decode without migration`() {
        val base = checkedBalanceUrl("https://query.test/mount/v1")
        assertEquals("/mount/v1/balance", customBalanceUrl(base, "/balance").encodedPath)
        assertEquals("/api/balance", customBalanceUrl(base, "https://query.test/api/balance").encodedPath)
        for (bad in listOf("https://other.test/balance", "//other.test/balance", "https://u:p@query.test/balance")) {
            assertThrows(IllegalArgumentException::class.java) { customBalanceUrl(base, bad) }
        }
        assertEquals(BalanceQueryType.AUTO, Json.decodeFromString<BalanceOption>("{}").queryType)
    }

    @Test fun `strict balance expressions reject absent invalid and infinite operands without changing legacy semantics`() {
        for (body in listOf("{}", """{"data":{"total":"oops","used":2}}""", """{"data":{"total":2,"used":null}}""")) {
            assertThrows(Exception::class.java) { formatBalanceQuery(BalanceQueryType.CUSTOM, obj(body), "fixture.test", BalanceOption(resultPath = "data.total - data.used")) }
        }
        assertThrows(Exception::class.java) { formatBalanceQuery(BalanceQueryType.CUSTOM, obj("{}"), "fixture.test", BalanceOption(resultPath = "1/0")) }
        assertEquals("0", me.rerere.common.http.evaluateJsonExpr("missing - absent", obj("{}")))
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.FRANCE)
            assertEquals("1.2345", formatBalanceQuery(BalanceQueryType.CUSTOM, obj("""{"balance":1.2345}"""), "fixture.test", BalanceOption(resultPath = "balance")))
        } finally { java.util.Locale.setDefault(previous) }
    }

    @Test fun `model official templates are removed from selection but old serialized values remain readable`() {
        val vendors = listOf(BalanceQueryType.DEEPSEEK, BalanceQueryType.MOONSHOT, BalanceQueryType.STEPFUN, BalanceQueryType.MIMO)
        for (vendor in vendors) {
            assertFalse(vendor in selectableBalanceQueries)
            assertEquals(BalanceQueryType.AUTO, Json.decodeFromString<BalanceOption>("""{"queryType":"${vendor.name}"}""").queryType.balanceQuerySelection())
        }
        assertTrue(BalanceQueryType.CUSTOM in selectableBalanceQueries)
        assertTrue(BalanceQueryType.NEWAPI_ACCOUNT in selectableBalanceQueries)
        assertTrue(BalanceQueryType.OPENROUTER in selectableBalanceQueries)
    }

    @Test fun `Kimi automatic wallet follows domestic and international URLs despite stale manual vendor settings`() = runBlocking {
        val sent = mutableListOf<Request>()
        val client = client { request ->
            sent += request
            assertEquals("/v1/users/me/balance", request.url.encodedPath)
            assertEquals("GET", request.method)
            assertEquals("Bearer configured-key", request.header("Authorization"))
            200 to """{"code":0,"status":true,"data":{"available_balance":49.58894,"voucher_balance":46.58893,"cash_balance":3.00001}}"""
        }
        try {
            val service = BalanceQueryService(client)
            val option = BalanceOption(queryType = BalanceQueryType.DEEPSEEK, method = "POST", apiPath = "/old",
                resultPath = "absent", requestBody = "broken-json")
            val a = ProviderSetting.Google(name = "Arbitrary name", baseUrl = "https://api.moonshot.cn/v1beta", apiKey = "configured-key",
                gatewayType = GatewayType.SUB2API, balanceOption = option)
            assertEquals("49.58894 CNY", service.query(a))
            assertEquals("49.58894 USD", service.query(a.copy(baseUrl = "https://api.moonshot.ai/v1")))
            assertEquals(listOf("api.moonshot.cn", "api.moonshot.ai"), sent.map { it.url.host })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `automatic official selection honors balance override URL and does not mutate provider settings`() = runBlocking {
        val client = client { request ->
            assertEquals("api.moonshot.ai", request.url.host)
            assertEquals("/v1/users/me/balance", request.url.encodedPath)
            assertEquals("Bearer query-key", request.header("Authorization"))
            200 to """{"data":{"available_balance":5}}"""
        }
        try {
            val setting = ProviderSetting.Claude(baseUrl = "https://chat.test/v1", apiKey = "chat-key",
                balanceOption = BalanceOption(baseUrl = "https://api.moonshot.ai/v1", apiKey = "query-key"))
            val before = setting.toString()
            assertEquals("5 USD", BalanceQueryService(client).query(setting))
            assertEquals(before, setting.toString())
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `regional units match exact normalized official hosts without using generic TLD guesses`() {
        val body = obj("""{"data":{"available_balance":3,"totalBalance":4}}""")
        assertEquals("3 CNY", formatBalanceQuery(BalanceQueryType.MOONSHOT, body, "API.MOONSHOT.CN.", BalanceOption()))
        assertEquals("3 USD", formatBalanceQuery(BalanceQueryType.MOONSHOT, body, "api.moonshot.ai", BalanceOption()))
        assertEquals("4 credits", formatBalanceQuery(BalanceQueryType.SILICONFLOW, body, "proxy.cn", BalanceOption(unit = "credits")))
        assertNull(detectBalanceQueryType("api.kimi.com")) // Kimi Code is a separate service, not a Moonshot wallet.
        assertNull(detectBalanceQueryType("api.moonshot.cn.evil.test"))
    }
}
