package me.rerere.ai.provider

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class OneApiGatewaysTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private val status = obj("""{"quota_per_unit":1000,"quota_display_type":"USD","display_in_currency":true,"version":"fixture","system_name":"Fixture"}""")
    private val token = obj("""{"code":true,"data":{"object":"token_usage","total_available":2500,"unlimited_quota":false,"expires_at":-1,"user_quota":{"total_available":5000}}}""")
    private fun client(block: (Request) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val (code, body) = block(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test fun `quota uses site metadata and keeps key account and unknown units distinct`() {
        assertEquals("密钥剩余 $2.5 · 账户剩余 $5", formatNewApiBalance(token, status))
        assertEquals("密钥剩余 2500 quota · 账户剩余 5000 quota", formatNewApiBalance(token, null))
        assertTrue(formatNewApiBalance(token, JsonObject(status + ("quota_display_type" to JsonPrimitive("CNY")))).contains("2500 quota"))
        val expired = obj("""{"code":true,"data":{"object":"token_usage","unlimited_quota":true,"expires_at":10}}""")
        assertEquals("密钥不限额 · 密钥已过期", formatNewApiBalance(expired, status, 11))
        for (bad in listOf("{}", """{"success":false,"data":{}}""", """{"code":true,"data":{"object":"token_usage","unlimited_quota":false}}""")) {
            assertThrows(IllegalStateException::class.java) { formatNewApiBalance(obj(bad), status) }
        }
    }

    @Test fun `billing conversion uses cent scale and exact unlimited sentinel`() {
        val grant = obj("""{"object":"billing_subscription","hard_limit_usd":10}""")
        val usage = obj("""{"object":"list","total_usage":125}""")
        assertEquals("站点剩余金额（单位以站点为准） 8.75", formatOneApiBalance(grant, usage, status))
        assertEquals("站点展示：不限额", formatOneApiBalance(obj("""{"object":"billing_subscription","hard_limit_usd":100000000}"""), usage, null))
        assertTrue(formatOneApiBalance(obj("""{"object":"billing_subscription","hard_limit_usd":100000001}"""), usage, null).contains("99999999.75"))
    }

    @Test fun `fixed endpoints preserve mounts and reject embedded credentials`() {
        for (suffix in listOf("/v1", "/v1beta", "/v1beta/openai", "/v1/")) {
            assertEquals("https://fixture.test/mount/api/usage/token/", oneApiUrl("https://fixture.test/mount$suffix", "api/usage/token/").toString())
        }
        assertNull(oneApiUrl("https://user:pass@fixture.test/v1", "api/status"))
        assertNull(oneApiUrl("https://fixture.test/v1?key=secret", "api/status"))
    }

    @Test fun `auto identification is public cached and balance uses only inference key`() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = client { request ->
            requests += request
            when (request.url.encodedPath) {
                "/mount/api/status" -> { assertNull(request.header("Authorization")); 200 to buildJsonObject { put("success", true); put("data", status) }.toString() }
                "/mount/api/usage/token/" -> { assertEquals("Bearer fixture-key", request.header("Authorization")); 200 to token.toString() }
                else -> 404 to "{}"
            }
        }
        try {
            val service = Sub2ApiGateway(client)
            val setting = ProviderSetting.OpenAI(baseUrl = "https://fixture.test/mount/v1", apiKey = "fixture-key")
            repeat(2) { assertEquals(GatewayType.NEWAPI, service.resolve(setting)) }
            assertEquals(1, requests.count { it.url.encodedPath.endsWith("api/status") })
            assertEquals("密钥剩余 $2.5 · 账户剩余 $5", service.fixedBalance(setting))
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun `auth rate limit and HTTP200 business failures remain errors`() = runBlocking {
        for ((code, body) in listOf(401 to "{}", 403 to "{}", 429 to "{}", 200 to """{"code":false,"message":"denied"}""")) {
            val client = client { request -> if (request.url.encodedPath.endsWith("api/status")) 404 to "{}" else code to body }
            try {
                try { OneApiGateways(client).balance(ProviderSetting.Google(baseUrl = "https://fixture.test/v1beta", apiKey = "fixture"), GatewayType.NEWAPI); fail() }
                catch (expected: Exception) {
                    if (code != 200) assertEquals(code, expected.providerStatusCode())
                    else assertTrue(expected.message!!.contains("有效余额"))
                }
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
    }

    @Test fun `Gemini affinity is stable isolated and does not invent cache body params`() = runBlocking {
        val client = client { 404 to "{}" }
        try {
            val service = Sub2ApiGateway(client)
            val setting = ProviderSetting.Google(apiKey = "fixture", gatewayType = GatewayType.NEWAPI)
            val params = TextGenerationParams(Model(modelId = "gemini-3.5-flash"), conversationKey = "same")
            val first = service.prepare(setting, listOf(UIMessage.user("first")), params)!!
            val next = service.prepare(setting, listOf(UIMessage.user("second")), params)!!
            assertEquals(first.params.customHeaders, next.params.customHeaders)
            assertTrue(first.params.customBody.isEmpty())
            assertEquals("X-Rikka-Session", first.params.customHeaders.single().name)
            assertNotEquals(first.params.customHeaders, service.prepare(setting.copy(apiKey = "other"), emptyList(), params)!!.params.customHeaders)
            assertNotEquals(first.params.customHeaders, service.prepare(setting, emptyList(), params.copy(conversationKey = "other"))!!.params.customHeaders)
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }
}
