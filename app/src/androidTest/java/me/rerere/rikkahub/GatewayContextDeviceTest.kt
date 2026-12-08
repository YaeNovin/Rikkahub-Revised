package me.rerere.rikkahub

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.provider.providers.openai.OpenAIProvider
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.ai.tools.local.createTextToSpeechTool
import me.rerere.rikkahub.data.ai.transformers.applyTimeReminder
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.pages.setting.components.ProviderConfigure
import me.rerere.rikkahub.ui.pages.setting.components.SettingProviderBalanceOption
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.tts.provider.TTSProviderSetting
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Device execution of production codecs and settings with synthetic accounts/intercepted HTTP. */
class GatewayContextDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var host: ComponentActivity
    private val model = Model(modelId = "gemini-3.5-flash", abilities = listOf(ModelAbility.TOOL))
    private val params get() = TextGenerationParams(model, conversationKey = "device-fixture")
    private val nativeOK = """{"candidates":[{"content":{"role":"model","parts":[{"text":"fixture answer","thoughtSignature":"signature-a"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":5000,"candidatesTokenCount":1,"cachedContentTokenCount":4096}}"""
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun body(request: Request): JsonObject {
        val buffer = Buffer(); request.body!!.writeTo(buffer)
        return obj(buffer.readUtf8())
    }
    private fun client(block: (Request) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val (code, result) = block(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .body(result.toResponseBody((if (result.startsWith("data:")) "text/event-stream" else "application/json").toMediaType())).build()
    }.build()
    private fun record(name: String, values: JsonObject) {
        File(context.filesDir, "gateway-context-qa").apply { mkdirs() }.resolve("$name.json").writeText(values.toString())
    }

    @Before fun launchIsolatedHost() {
        check(context.packageName.endsWith(".revised.speechqa")) { "Use scripts/speech-device-qa.init.gradle" }
        val app = context.applicationContext as Application
        val resumed = CountDownLatch(1)
        val callback = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity.javaClass == ComponentActivity::class.java) { host = activity as ComponentActivity; resumed.countDown() }
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        }
        instrumentation.runOnMainSync { app.registerActivityLifecycleCallbacks(callback) }
        try {
            val cmd = "am start -W -f 0x10008000 -n ${context.packageName}/androidx.activity.ComponentActivity"
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
            check(resumed.await(20, TimeUnit.SECONDS))
        } finally { instrumentation.runOnMainSync { app.unregisterActivityLifecycleCallbacks(callback) } }
    }
    @After fun closeHost() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    @Test fun remotePairingErrorRecoversAndLaterTurnsRemainUsable() = runBlocking {
        val seen = mutableListOf<JsonObject>()
        val client = client { request ->
            seen += body(request)
            if (seen.size == 1) 400 to """{"error":{"message":"functionResponse id must refer to one matching functionCall"}}"""
            else 200 to nativeOK
        }
        try {
            val api = GoogleProvider(client)
            val setting = ProviderSetting.Google(baseUrl = "https://fixture.invalid/v1beta", apiKey = "fixture", gatewayType = GatewayType.GENERIC)
            val oldTool = UIMessagePart.Tool("old", "lookup", "{}", output = listOf(UIMessagePart.Text("completed action")),
                metadata = obj("""{"functionCallId":"provider-old","thoughtSignature":"old-signature"}"""))
            val history = listOf(UIMessage.user("old question"), UIMessage.assistant("").copy(parts = listOf(oldTool)), UIMessage.user("continue"))
            val original = history.toString()
            val answer = api.generateText(setting, history, params)
            assertEquals("fixture answer", answer.message.toText())
            assertTrue(seen[0].toString().contains("functionResponse"))
            assertFalse(seen[1].toString().contains("functionResponse"))
            assertTrue(seen[1].toString().contains("historical_tool_record"))
            assertEquals(original, history.toString())
            api.generateText(setting, history + answer.message + UIMessage.user("next"), params)
            assertEquals(3, seen.size)
            assertFalse(seen.last().toString().contains("functionResponse"))
            val newTool = UIMessage.assistant("").copy(parts = listOf(oldTool.copy(output = listOf(UIMessagePart.Text("new result")),
                metadata = obj("""{"functionCallId":"new-provider-call","thoughtSignature":"new-signature"}"""))))
            api.generateText(setting, history + answer.message + UIMessage.user("use tool") + newTool, params)
            assertTrue(seen.last().toString().contains("new-provider-call"))
            assertTrue(seen.last().toString().contains("functionResponse"))
            record("remote-recovery", buildJsonObject { put("requests", seen.size); put("history_unchanged", true); put("continued", true) })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun streamingIdsAndSignaturesSurviveFragmentsAndArePairedOnNextRequest() = runBlocking {
        val seen = mutableListOf<JsonObject>()
        val client = client { request ->
            seen += body(request)
            if (request.url.queryParameter("alt") == "sse") 200 to ("data: " +
                """{"candidates":[{"content":{"parts":[{"functionCall":{"id":"call-a","name":"lookup","args":{}},"thoughtSignature":"signed"}]}}]}""" + "\n\n" +
                "data: " + """{"candidates":[{"content":{"parts":[{"functionCall":{"name":"lookup","args":{"q":"value"}}}]},"finishReason":"STOP"}]}""" + "\n\n")
            else 200 to nativeOK
        }
        try {
            val api = GoogleProvider(client)
            val setting = ProviderSetting.Google(baseUrl = "https://fixture.invalid/v1beta", apiKey = "fixture", gatewayType = GatewayType.GENERIC)
            val source = listOf(UIMessage.user("lookup"))
            val handler = StreamChunkHandler(model)
            var messages = source
            api.streamText(setting, source, params).collect { messages = handler.handle(messages, it) }
            val tool = messages.last().getTools().single()
            assertEquals("call-a", tool.metadata!!["functionCallId"]!!.jsonPrimitive.content)
            assertEquals("signed", tool.metadata!!["thoughtSignature"]!!.jsonPrimitive.content)
            assertEquals("value", tool.inputAsJson().jsonObject["q"]!!.jsonPrimitive.content)
            val completed = messages.dropLast(1) + messages.last().copy(parts = listOf(tool.copy(output = listOf(UIMessagePart.Text("ok")))))
            api.generateText(setting, completed, params)
            val parts = seen.last()["contents"]!!.jsonArray.flatMap { it.jsonObject["parts"]!!.jsonArray }.map { it.jsonObject }
            assertEquals("call-a", parts.single { "functionCall" in it }["functionCall"]!!.jsonObject["id"]!!.jsonPrimitive.content)
            assertEquals("call-a", parts.single { "functionResponse" in it }["functionResponse"]!!.jsonObject["id"]!!.jsonPrimitive.content)
            record("stream-pairing", buildJsonObject { put("paired", true); put("requests", seen.size) })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun newOneAndSubBalancesUseConfiguredKeyAndDistinguishErrors() = runBlocking {
        val client = client { request ->
            if (request.url.encodedPath.endsWith("api/status")) 200 to """{"success":true,"data":{"quota_per_unit":1000,"quota_display_type":"USD","version":"fixture","system_name":"fixture"}}"""
            else if (request.header("Authorization") == "Bearer bad-key") 401 to "{}"
            else when {
                request.url.encodedPath.endsWith("api/usage/token/") -> 200 to """{"code":true,"data":{"object":"token_usage","total_available":2500,"unlimited_quota":false}}"""
                request.url.encodedPath.endsWith("billing/subscription") -> 200 to """{"object":"billing_subscription","hard_limit_usd":10}"""
                request.url.encodedPath.endsWith("billing/usage") -> 200 to """{"object":"list","total_usage":125}"""
                request.url.encodedPath.endsWith("v1/usage") -> 200 to """{"mode":"unrestricted","isValid":true,"balance":8}"""
                else -> 404 to "{}"
            }
        }
        try {
            val gateways = Sub2ApiGateway(client)
            val base = ProviderSetting.Google(baseUrl = "https://fixture.invalid/mount/v1beta", apiKey = "fixture")
            assertEquals("密钥剩余 $2.5", gateways.fixedBalance(base.copy(gatewayType = GatewayType.NEWAPI)))
            assertTrue(gateways.fixedBalance(base.copy(gatewayType = GatewayType.ONEAPI))!!.endsWith("8.75"))
            assertEquals("钱包 $8.00", gateways.fixedBalance(base.copy(gatewayType = GatewayType.SUB2API)))
            try { gateways.fixedBalance(base.copy(apiKey = "bad-key", gatewayType = GatewayType.NEWAPI)); fail() }
            catch (e: Exception) { assertEquals(401, e.providerStatusCode()) }
            record("balances", buildJsonObject { put("gateways", 3); put("auth_error_distinguished", true) })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun providerSwitchAndCacheAffinityAreIsolatedAndStable() = runBlocking {
        val seen = mutableListOf<Pair<Request, JsonObject>>()
        val client = client { request -> seen += request to body(request); 200 to nativeOK }
        try {
            val api = GoogleProvider(client)
            for (gateway in listOf(GatewayType.SUB2API, GatewayType.NEWAPI, GatewayType.ONEAPI)) {
                seen.clear()
                val a = ProviderSetting.Google(baseUrl = "https://fixture.invalid/v1beta", apiKey = "key-a", gatewayType = gateway)
                val b = a.copy(apiKey = "key-b")
                val user = UIMessage.user("first")
                val result = api.generateText(a, listOf(user), params)
                assertEquals(4096, result.usage!!.cachedTokens)
                val history = listOf(user, result.message, UIMessage.user("second"))
                api.generateText(b, history, params)
                api.generateText(a, history, params)
                assertFalse(seen[1].second.toString().contains("signature-a"))
                assertTrue(seen[2].second.toString().contains("signature-a"))
                assertTrue(seen.none { it.second.toString().contains("rikkahub_provider_scope") })
                if (gateway != GatewayType.SUB2API) {
                    assertEquals(seen[0].first.header("X-Rikka-Session"), seen[2].first.header("X-Rikka-Session"))
                    assertNotEquals(seen[0].first.header("X-Rikka-Session"), seen[1].first.header("X-Rikka-Session"))
                }
            }
            record("provider-cache-scope", buildJsonObject { put("gateway_cases", 3); put("A_B_A_passed", true); put("cached_usage_parsed", true) })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun compatibleChatAndResponsesRecoverWithoutReplayingTools() = runBlocking {
        for (responses in listOf(false, true)) {
            val seen = mutableListOf<JsonObject>()
            val client = client { request ->
                seen += body(request)
                if (seen.size == 1) 400 to """{"error":{"message":"functionResponse id must refer to one matching functionCall"}}"""
                else 200 to if (responses) """{"id":"r","output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":"recovered"}]}]}"""
                    else """{"id":"r","choices":[{"message":{"role":"assistant","content":"recovered"},"finish_reason":"stop"}]}"""
            }
            try {
                val api = OpenAIProvider(client)
                val setting = ProviderSetting.OpenAI(baseUrl = "https://fixture.invalid/v1", apiKey = "fixture", gatewayType = GatewayType.GENERIC, useResponseApi = responses)
                val history = listOf(UIMessage.user("old"), UIMessage.assistant("").copy(parts = listOf(
                    UIMessagePart.Tool("old", "lookup", "{}", output = listOf(UIMessagePart.Text("already completed"))))), UIMessage.user("continue"))
                assertEquals("recovered", api.generateText(setting, history, params).message.toText())
                assertEquals(2, seen.size)
                assertTrue(seen.last().toString().contains("historical_tool_record"))
                assertFalse(seen.last().toString().contains("tool_calls"))
                api.generateText(setting, history + UIMessage.assistant("recovered") + UIMessage.user("next"), params)
                assertEquals(3, seen.size)
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
        record("compatible-recovery", buildJsonObject { put("protocols", 2); put("continued", true) })
    }

    @Test fun realLoopbackHttpBalanceAndPublicDetectionWorkOnDevice() = runBlocking {
        val server = java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        val worker = kotlin.concurrent.thread(isDaemon = true, name = "GatewayFixture") {
            while (!server.isClosed) {
                try { server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader()
                    val first = reader.readLine() ?: return@use
                    val headers = mutableListOf<String>()
                    while (true) { val line = reader.readLine() ?: break; if (line.isEmpty()) break; headers += line }
                    seen += first
                    val path = first.split(' ')[1]
                    val data = when {
                        path.endsWith("/api/status") -> {
                            check(headers.none { it.startsWith("Authorization:", true) })
                            """{"success":true,"data":{"quota_per_unit":1000,"quota_display_type":"USD","version":"fixture","system_name":"fixture"}}"""
                        }
                        path.endsWith("/api/usage/token/") -> {
                            check(headers.any { it.equals("Authorization: Bearer fixture", true) })
                            """{"code":true,"data":{"object":"token_usage","total_available":2000,"unlimited_quota":false}}"""
                        }
                        else -> "{}"
                    }
                    val bytes = data.toByteArray()
                    val status = if (path.endsWith("api/status") || path.endsWith("api/usage/token/")) 200 else 404
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 $status Fixture\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes); flush()
                    }
                } } catch (e: Exception) { if (!server.isClosed) throw e }
            }
        }
        val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
        try {
            val gateways = Sub2ApiGateway(client)
            val setting = ProviderSetting.Google(baseUrl = "http://127.0.0.1:${server.localPort}/mount/v1beta", apiKey = "fixture")
            assertEquals(GatewayType.NEWAPI, gateways.resolve(setting))
            assertEquals("密钥剩余 $2", gateways.fixedBalance(setting))
            assertEquals(3, seen.size) // failed Sub2 signature probe, public status, balance
            record("loopback-http", buildJsonObject { put("requests", seen.size); put("public_probe_without_key", true); put("authenticated_balance", true) })
        } finally { server.close(); worker.join(1000); client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun timeReminderIsStableAfterSerializationZoneChangeAndAppendingTurns() {
        val first = UIMessage.user("first").copy(createdAt = LocalDateTime(2026, 12, 8, 10, 0), timestampZoneId = "Asia/Shanghai")
        val original = applyTimeReminder(listOf(first))
        val previous = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
            assertEquals(original, applyTimeReminder(listOf(first)))
            assertEquals(original, applyTimeReminder(Json.decodeFromString<List<UIMessage>>(Json.encodeToString(listOf(first)))))
            val next = UIMessage.user("later").copy(createdAt = LocalDateTime(2026, 12, 8, 12, 0), timestampZoneId = "Asia/Shanghai")
            assertEquals(original.first(), applyTimeReminder(listOf(first, next)).first())
            val legacy = first.copy(timestampZoneId = null)
            assertTrue(applyTimeReminder(listOf(legacy)).single().toText().contains("original timezone not recorded"))
            assertEquals(first.id, original.single().id)
            record("time-reminder", buildJsonObject { put("stable_prefix", true); put("turn_count_unchanged", true) })
        } finally { java.util.TimeZone.setDefault(previous) }
    }

    @Test fun largeMediaUploadCacheIsReusedWithinAccountAndIsolatedAcrossAccounts() = runBlocking {
        val media = File(context.cacheDir, "gateway-fixture-large.mp3")
        java.io.RandomAccessFile(media, "rw").use { it.setLength(9L * 1024 * 1024) }
        val uploads = mutableListOf<String>()
        val sent = mutableListOf<JsonObject>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val key = request.header("x-goog-api-key") ?: error("missing fixture key")
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
            val result = when {
                request.header("X-Goog-Upload-Command") == "start" -> {
                    uploads += key
                    response.header("X-Goog-Upload-URL", "https://generativelanguage.googleapis.com/fixture-upload/$key")
                    "{}"
                }
                request.header("X-Goog-Upload-Command") == "upload, finalize" || request.url.encodedPath.startsWith("/v1beta/files/") ->
                    """{"file":{"uri":"https://generativelanguage.googleapis.com/v1beta/files/$key","name":"files/$key","state":"ACTIVE","mimeType":"audio/mpeg"}}"""
                else -> { sent += body(request); nativeOK }
            }
            response.body(result.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val api = GoogleProvider(client)
            val a = ProviderSetting.Google(apiKey = "key-a", gatewayType = GatewayType.GENERIC)
            val b = a.copy(apiKey = "key-b")
            val history = listOf(UIMessage.user("listen").copy(parts = listOf(UIMessagePart.Text("listen"), UIMessagePart.Audio(android.net.Uri.fromFile(media).toString()))))
            for (setting in listOf(a, a, b, a)) api.generateText(setting, history, params)
            assertEquals(listOf("key-a", "key-b"), uploads)
            assertEquals(4, sent.size)
            assertTrue(sent[0].toString().contains("files/key-a"))
            assertTrue(sent[1].toString().contains("files/key-a"))
            assertTrue(sent[2].toString().contains("files/key-b"))
            assertFalse(sent[2].toString().contains("files/key-a"))
            assertTrue(sent[3].toString().contains("files/key-a"))
            assertTrue(sent.none { it.toString().contains("inlineData") })
            record("media-cache-scope", buildJsonObject { put("file_bytes", media.length()); put("generation_requests", sent.size); put("uploads", uploads.size); put("account_isolation", true) })
        } finally { media.delete(); client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun speechContractIsOnlyInToolDefinitionAcrossProtocols() = runBlocking {
        for (protocol in listOf("google", "interactions", "chat", "responses", "claude")) {
            val seen = mutableListOf<JsonObject>()
            val client = client { request -> seen += body(request); 400 to """{"error":{"message":"fixture"}}""" }
            try {
                val tts = TTSProviderSetting.MiMo(model = "mimo-v2.5-tts", apiKey = "speech-secret")
                val tool = createTextToSpeechTool(tts, { tts }) { _, _ -> error("No playback") }
                val setting: ProviderSetting = when (protocol) {
                    "google", "interactions" -> ProviderSetting.Google(baseUrl = "https://fixture.invalid/v1beta", apiKey = "fixture", gatewayType = GatewayType.GENERIC, useInteractionsApi = protocol == "interactions")
                    "claude" -> ProviderSetting.Claude(baseUrl = "https://fixture.invalid/v1", apiKey = "fixture", gatewayType = GatewayType.GENERIC)
                    else -> ProviderSetting.OpenAI(baseUrl = "https://fixture.invalid/v1", apiKey = "fixture", gatewayType = GatewayType.GENERIC, useResponseApi = protocol == "responses")
                }
                val manager = ProviderManager(client, context)
                val api = manager.getProviderByType(setting)
                for (stream in listOf(false, true)) {
                    try {
                        if (stream) api.streamText(setting, listOf(UIMessage.system("keep"), UIMessage.user("speak")), params.copy(tools = listOf(tool))).toList()
                        else api.generateText(setting, listOf(UIMessage.system("keep"), UIMessage.user("speak")), params.copy(tools = listOf(tool)))
                        fail()
                    } catch (e: Exception) { assertEquals(400, e.providerStatusCode()) }
                    val wire = seen.last()
                    assertEquals(1, Regex("contract_version").findAll(wire.toString()).count())
                    assertFalse(JsonObject(wire.filterKeys { it != "tools" }).toString().contains("mimo-v2.5-tts"))
                    assertFalse(wire.toString().contains("speech-secret"))
                }
            } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
        }
        record("speech-dedup", buildJsonObject { put("protocols", 5); put("request_cases", 10); put("one_contract", true) })
    }

    @Test fun gatewayControlsAndBalanceExplanationsWorkInLightAndDark() {
        var dark by mutableStateOf(false)
        var balance by mutableStateOf(false)
        var setting by mutableStateOf<ProviderSetting>(ProviderSetting.Google(builtIn = true, apiKey = "fixture", gatewayType = GatewayType.NEWAPI))
        compose.runOnUiThread { host.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides dark,
                    LocalToaster provides com.dokar.sonner.rememberToasterState()) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                            if (balance) SettingProviderBalanceOption(setting, setting.balanceOption) {}
                            else ProviderConfigure(setting) { setting = it }
                        }
                    }
                }
            }
        } }
        for (mode in listOf(false, true)) {
            compose.runOnUiThread { dark = mode; balance = false; setting = (setting as ProviderSetting.Google).copy(gatewayType = GatewayType.NEWAPI) }
            compose.onNodeWithText("网关适配").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("NewAPI").performScrollTo().performClick()
            compose.onNodeWithText("OneAPI / Billing 兼容").performClick()
            compose.waitForIdle()
            assertEquals(GatewayType.ONEAPI, setting.gatewayType)
            compose.runOnUiThread { balance = true }
            compose.onAllNodes(hasClickAction()).onFirst().performClick()
            compose.onNodeWithText("OneAPI 使用", substring = true).assertIsDisplayed()
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            val file = File(context.filesDir, "gateway-context-qa/balance-${if (mode) "dark" else "light"}.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        record("forms", buildJsonObject { put("themes", 2); put("profile_switch", true) })
    }

    @Test fun customBalanceQueriesUseQueryCredentialsAcrossAllProtocols() = runBlocking {
        val requests = mutableListOf<Request>()
        val client = client { request ->
            requests += request
            assertEquals("POST", request.method)
            assertEquals("Bearer query-only", request.header("Authorization"))
            assertEquals("42", request.header("Query-User"))
            assertEquals("query-only", body(request)["key"]!!.jsonPrimitive.content)
            200 to """{"data":{"total":30,"used":4.5}}"""
        }
        try {
            val option = BalanceOption(queryType = BalanceQueryType.CUSTOM, baseUrl = "https://query.invalid/api", apiKey = "query-only", userId = "42",
                apiPath = "/balance", method = "POST", requestBody = """{"key":"{{apiKey}}"}""", headers = listOf(CustomHeader("Query-User", "{{userId}}")),
                resultPath = "data.total - data.used", unit = "USD")
            val manager = ProviderManager(client, context)
            for (setting in listOf<ProviderSetting>(ProviderSetting.Google(apiKey = "chat-key", balanceOption = option),
                ProviderSetting.OpenAI(apiKey = "chat-key", balanceOption = option), ProviderSetting.Claude(apiKey = "chat-key", balanceOption = option))) {
                assertEquals("25.5 USD", manager.getBalance(setting))
                assertEquals("chat-key", setting.gatewayApiKey())
            }
            record("balance-protocols", buildJsonObject { put("protocols", 3); put("requests", requests.size); put("credentials_isolated", true) })
        } finally { client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    }

    @Test fun balanceTestButtonUsesRealPostHttpAndSupportsBothThemes() {
        val server = java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
        val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        val worker = kotlin.concurrent.thread(isDaemon = true) {
            while (!server.isClosed) try { server.accept().use { socket ->
                socket.soTimeout = 5000
                val input = socket.getInputStream().bufferedReader()
                val request = input.readLine()
                val headers = mutableListOf<String>()
                while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break; headers += line }
                val length = headers.firstOrNull { it.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
                val chars = CharArray(length); var count = 0
                while (count < length) { val n = input.read(chars, count, length - count); if (n < 0) break; count += n }
                check(request.startsWith("POST /api/balance "))
                check(headers.any { it.equals("Authorization: Bearer query-fixture", true) })
                check(obj(String(chars))["key"] == JsonPrimitive("query-fixture"))
                seen += request
                val bytes = """{"data":{"balance":25.5}}""".toByteArray()
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush()
                }
            } } catch (e: Exception) { if (!server.isClosed) throw e }
        }
        try {
            var dark by mutableStateOf(false)
            var setting by mutableStateOf<ProviderSetting>(ProviderSetting.Google(apiKey = "chat-fixture", gatewayType = GatewayType.GENERIC,
                balanceOption = BalanceOption(enabled = true, queryType = BalanceQueryType.CUSTOM, baseUrl = "http://127.0.0.1:${server.localPort}/api",
                    apiKey = "query-fixture", method = "POST", apiPath = "/balance", requestBody = """{"key":"{{apiKey}}"}""", resultPath = "data.balance", unit = "USD")))
            compose.runOnUiThread { host.setContent {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides dark) {
                        Surface(Modifier.fillMaxSize()) { Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                            SettingProviderBalanceOption(setting, setting.balanceOption) { setting = setting.copyProvider(balanceOption = it) }
                        } }
                    }
                }
            } }
            compose.onNodeWithContentDescription("展开余额设置").performClick()
            for (mode in listOf(false, true)) {
                compose.runOnUiThread { dark = mode }
                compose.onNodeWithText("测试余额查询").performScrollTo().performClick()
                compose.waitUntil(15_000) { seen.size == if (mode) 2 else 1 }
                compose.waitUntil(15_000) { compose.onAllNodesWithText("25.5 USD").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("25.5 USD").performScrollTo().assertIsDisplayed()
                val file = File(context.filesDir, "gateway-context-qa/custom-balance-${if (mode) "dark" else "light"}.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                assertEquals("chat-fixture", setting.gatewayApiKey())
            }
            record("balance-query-ui", buildJsonObject { put("http_posts", seen.size); put("themes", 2); put("test_button", true) })
        } finally { server.close(); worker.join(1000) }
    }

    @Test fun balanceRowCanRefreshAndMarksLastGoodValueOnTemporaryFailure() {
        val server = java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
        val count = java.util.concurrent.atomic.AtomicInteger()
        val worker = kotlin.concurrent.thread(isDaemon = true) {
            while (!server.isClosed) try { server.accept().use { socket ->
                socket.soTimeout = 5000
                val input = socket.getInputStream().bufferedReader()
                input.readLine()
                while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break }
                val code = if (count.incrementAndGet() == 1) 200 else 503
                val bytes = """{"data":{"balance":25.5}}""".toByteArray()
                socket.getOutputStream().apply {
                    write("HTTP/1.1 $code Fixture\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush()
                }
            } } catch (e: Exception) { if (!server.isClosed) throw e }
        }
        try {
            val setting = ProviderSetting.Google(apiKey = "fixture", balanceOption = BalanceOption(enabled = true,
                queryType = BalanceQueryType.CUSTOM, baseUrl = "http://127.0.0.1:${server.localPort}", apiPath = "/balance", resultPath = "data.balance", unit = "USD"))
            compose.runOnUiThread { host.setContent {
                MaterialTheme { CompositionLocalProvider(LocalSettings provides Settings()) {
                    Surface(Modifier.fillMaxSize()) { me.rerere.rikkahub.ui.components.ai.ProviderBalanceText(setting, maxLines = 4) }
                } }
            } }
            compose.waitUntil(15000) { compose.onAllNodesWithText("25.5 USD").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("25.5 USD").performClick()
            compose.waitUntil(15000) { compose.onAllNodesWithText("刷新失败", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("25.5 USD（刷新失败）").assertIsDisplayed()
            assertEquals(2, count.get())
            record("balance-refresh", buildJsonObject { put("requests", count.get()); put("last_good_marked", true) })
        } finally { server.close(); worker.join(1000) }
    }
}
