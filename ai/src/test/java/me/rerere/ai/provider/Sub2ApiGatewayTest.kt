package me.rerere.ai.provider

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessage
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class Sub2ApiGatewayTest {
    private fun client(handler: (Request) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(handler(chain.request()).toResponseBody("application/json".toMediaType())).build()
    }.build()
    private val gemini = Model(modelId = "gemini-4-neon")

    @Test fun `API suffixes and reverse proxy prefixes resolve to the same fixed endpoint`() {
        listOf("https://a.test/proxy", "https://a.test/proxy/v1/", "https://a.test/proxy/v1beta").forEach {
            assertEquals("https://a.test/proxy/v1/usage", sub2ApiUrl(it, "usage").toString())
        }
        assertNull(sub2ApiUrl("https://a.test/v1?key=secret", "usage"))
        assertNull(sub2ApiUrl("https://name:secret@a.test/v1", "usage"))
    }

    @Test fun `autodetection requires the exact signature and caches only the identity`() = runBlocking {
        var calls = 0
        val service = Sub2ApiGateway(client { request ->
            calls++
            assertEquals("/proxy/v1/sub2api/billing", request.url.encodedPath)
            assertTrue(request.header("Authorization") in setOf("Bearer test-key", "Bearer other"))
            """{"object":"sub2api.key_billing","schema_version":1} """
        })
        val setting = ProviderSetting.OpenAI(baseUrl = "https://a.test/proxy/v1", apiKey = "test-key")
        assertTrue(service.isSub2Api(setting))
        assertTrue(service.isSub2Api(setting))
        assertEquals(1, calls)
        assertTrue(service.isSub2Api(setting.copy(apiKey = "other")))
        assertEquals(2, calls)
    }

    @Test fun `domain names and unrelated JSON do not identify a gateway`() = runBlocking {
        val service = Sub2ApiGateway(client { """{"remaining":100,"object":"account"}""" })
        assertFalse(service.isSub2Api(ProviderSetting.OpenAI(baseUrl = "https://sub2api.example/v1", apiKey = "test")))
        assertFalse(service.isSub2Api(ProviderSetting.OpenAI(apiKey = "test")))
    }

    @Test fun `manual generic and official interactions avoid all probes`() = runBlocking {
        val service = Sub2ApiGateway(client { error("must not make a request") })
        assertFalse(service.isSub2Api(ProviderSetting.OpenAI(gatewayType = GatewayType.GENERIC)))
        assertFalse(service.isSub2Api(ProviderSetting.Google(useInteractionsApi = true, gatewayType = GatewayType.SUB2API)))
    }

    @Test fun `one configured credential and conversation affinity survive request and process changes`() = runBlocking {
        val service = Sub2ApiGateway(client { error("manual profile must not probe") })
        val setting = ProviderSetting.OpenAI(baseUrl = "https://a.test/v1", apiKey = "single-key", gatewayType = GatewayType.SUB2API)
        val params = TextGenerationParams(model = gemini, conversationKey = "conversation", requestId = "first")
        val first = service.prepare(setting, listOf(UIMessage.user("hello")), params)!!
        val second = Sub2ApiGateway(client { error("manual profile must not probe") })
            .prepare(setting.copy(apiKey = " single-key "), listOf(UIMessage.user("different")), params.copy(requestId = "next"))!!
        assertEquals("single-key", first.apiKey)
        assertEquals(first.apiKey, second.apiKey)
        assertEquals(first.params.customBody, second.params.customBody)
        assertEquals(first.params.customHeaders, second.params.customHeaders)
        val nextConversation = service.prepare(setting, listOf(UIMessage.user("hello")), params.copy(conversationKey = "other"))!!
        assertNotEquals(first.params.customBody, nextConversation.params.customBody)
        assertFalse(first.params.customBody.toString().contains("conversation"))
    }

    @Test fun `native Gemini uses configured key without OpenAI fields and explicit user settings win`() = runBlocking {
        val service = Sub2ApiGateway(client { error("manual profile must not probe") })
        val params = TextGenerationParams(model = gemini, conversationKey = "test")
        val google = ProviderSetting.Google(apiKey = "single-key", gatewayType = GatewayType.SUB2API)
        val native = service.prepare(google, emptyList(), params)!!
        assertEquals("single-key", native.apiKey)
        assertTrue(native.params.customBody.isEmpty())
        assertTrue(native.params.customHeaders.isEmpty())
        val configured = params.copy(customHeaders = listOf(CustomHeader("SESSION_ID", "mine")),
            customBody = listOf(CustomBody("prompt_cache_key", JsonPrimitive("mine"))))
        val openai = service.prepare(ProviderSetting.OpenAI(apiKey = "a", gatewayType = GatewayType.SUB2API), emptyList(), configured)!!
        assertEquals(configured.customBody, openai.params.customBody)
        assertEquals(configured.customHeaders, openai.params.customHeaders)
        // Model custom parameters override the assistant's earlier entry, as on the wire.
        val overridden = service.prepare(ProviderSetting.OpenAI(apiKey = "a", gatewayType = GatewayType.SUB2API), emptyList(),
            params.copy(customBody = listOf(CustomBody("prompt_cache_key", JsonPrimitive("assistant")),
                CustomBody("prompt_cache_key", JsonPrimitive("model")))))!!
        assertEquals("model", overridden.params.customHeaders.single().value)
    }

    @Test fun `wallet key quota and window-only quota remain distinct`() {
        fun format(text: String) = formatSub2ApiBalance(Json.parseToJsonElement(text).jsonObject)
        assertEquals("钱包 $12.35", format("""{"isValid":true,"mode":"unrestricted","balance":12.345}"""))
        assertEquals("密钥剩余 $3.00", format("""{"isValid":true,"mode":"quota_limited","quota":{"remaining":3}}"""))
        assertEquals("5小时 $0.00 · 周 $15.00", format("""{"isValid":true,"mode":"quota_limited","rate_limits":[{"window":"5h","remaining":0},{"window":"7d","remaining":15}]}"""))
        assertEquals("订阅不限额", format("""{"isValid":true,"mode":"unrestricted","remaining":-1}"""))
        assertEquals("订阅剩余 $0.00", format("""{"isValid":true,"mode":"unrestricted","remaining":0,"subscription":{}}"""))
    }

    @Test fun `missing subscription and error bodies do not become zero balances`() {
        for (body in listOf("""{"isValid":true,"mode":"unrestricted"}""", """{"error":{"message":"no"}}""")) {
            assertThrows(IllegalStateException::class.java) { formatSub2ApiBalance(Json.parseToJsonElement(body).jsonObject) }
        }
    }

    @Test fun `fixed balance request authenticates with the configured credential`() = runBlocking {
        val service = Sub2ApiGateway(client { request ->
            assertEquals("/prefix/v1/usage", request.url.encodedPath)
            assertEquals("1", request.url.queryParameter("days"))
            assertEquals("Bearer configured-key", request.header("Authorization"))
            """{"mode":"unrestricted","isValid":true,"balance":5}"""
        })
        assertEquals("钱包 $5.00", service.balance(ProviderSetting.Google(baseUrl = "https://a.test/prefix/v1beta", apiKey = " configured-key ")))
    }

    @Test fun `old settings decode with automatic profile and balance identity invalidates on endpoint or credentials`() {
        val setting = Json.decodeFromString<ProviderSetting.OpenAI>("{}")
        assertEquals(GatewayType.AUTO, setting.gatewayType)
        assertNotEquals(setting.balanceCacheIdentity(), setting.copy(apiKey = "other").balanceCacheIdentity())
        assertNotEquals(setting.balanceCacheIdentity(), setting.copy(baseUrl = "https://a.test/v1").balanceCacheIdentity())
    }

    @Test fun `switching provider account protocol and model isolates sessions and returning restores identity`() = runBlocking {
        val service = Sub2ApiGateway(client { error("manual profile must not probe") })
        val setting = ProviderSetting.OpenAI(apiKey = "key-a", baseUrl = "https://a.test/v1", gatewayType = GatewayType.SUB2API)
        val params = TextGenerationParams(model = gemini, conversationKey = "same")
        val first = service.prepare(setting, emptyList(), params)!!
        for (changed in listOf(setting.copy(id = kotlin.uuid.Uuid.random()), setting.copy(apiKey = "key-b"),
            setting.copy(baseUrl = "https://b.test/v1"), setting.copy(baseUrl = "https://a.test/proxy/v1"),
            setting.copy(useResponseApi = true), setting.copy(chatCompletionsPath = "/custom/chat"))) {
            val next = service.prepare(changed, emptyList(), params)!!
            assertNotEquals(first.params.customBody, next.params.customBody)
        }
        val otherModel = service.prepare(setting, emptyList(), params.copy(model = gemini.copy(modelId = "gemini-2.5-pro")))!!
        assertNotEquals(first.params.customBody, otherModel.params.customBody)
        assertEquals(first.params.customBody, service.prepare(setting, emptyList(), params)!!.params.customBody)
        assertEquals(first.params.customBody, service.prepare(setting.copy(baseUrl = "https://a.test/v1/"), emptyList(), params)!!.params.customBody)
    }

    @Test fun `a key pool cannot be silently interpreted as the configured single credential`() = runBlocking {
        val service = Sub2ApiGateway(client { error("manual profile must not probe") })
        val params = TextGenerationParams(model = gemini, conversationKey = "same")
        for (invalid in listOf("a b", "a,b", "a\nb")) {
            val setting = ProviderSetting.Google(apiKey = invalid, gatewayType = GatewayType.SUB2API)
            try { service.prepare(setting, emptyList(), params); fail("must reject a key pool") }
            catch (expected: IllegalArgumentException) { assertTrue(expected.message!!.contains("一个")) }
        }
    }

    @Test fun `non Gemini calls keep their original configuration and do not probe`() = runBlocking {
        val service = Sub2ApiGateway(client { error("must not probe") })
        assertNull(service.prepare(ProviderSetting.OpenAI(apiKey = "single-key"), emptyList(),
            TextGenerationParams(model = Model(modelId = "gpt-6.2-sol"), conversationKey = "same")))
    }
}
