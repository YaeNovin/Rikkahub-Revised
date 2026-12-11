package me.rerere.ai.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.providers.google.isGeminiModel
import me.rerere.ai.ui.UIMessage
import me.rerere.common.http.awaitAndUse
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

fun ProviderSetting.gatewayBaseUrl(): String = when (this) {
    is ProviderSetting.OpenAI -> baseUrl
    is ProviderSetting.Google -> baseUrl
    is ProviderSetting.Claude -> baseUrl
}

fun ProviderSetting.gatewayApiKey(): String = when (this) {
    is ProviderSetting.OpenAI -> apiKey
    is ProviderSetting.Google -> apiKey
    is ProviderSetting.Claude -> apiKey
}.trim()

internal fun gatewayHash(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

private fun String.isSingleCredential(): Boolean = isNotBlank() && none { it.isWhitespace() || it == ',' }

private fun ProviderSetting.sub2ApiCredential(): String = gatewayApiKey().also {
    require(it.isSingleCredential()) { "Sub2API 请填写一个有效的 API 密钥，不支持在此字段配置密钥池" }
}

/** Preserve reverse-proxy prefixes; remove only an actual API suffix. */
internal fun sub2ApiUrl(baseUrl: String, endpoint: String): HttpUrl? {
    val url = baseUrl.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) return null
    val path = url.encodedPath.trimEnd('/').removeSuffix("/v1beta").removeSuffix("/v1")
    return url.newBuilder().encodedPath("$path/v1/$endpoint").build()
}

// Also used by Compose keys: credentials are represented by a digest, never stored as cache keys.
fun ProviderSetting.balanceCacheIdentity(): String = gatewayHash(
    "${connectionCacheIdentity()}|$gatewayType|$balanceOption"
)

data class GatewayPreparation(val apiKey: String, val params: TextGenerationParams, val type: GatewayType = GatewayType.SUB2API)

/** Only identifies the configured origin. No model calls, price caching or cross-origin redirects. */
class Sub2ApiGateway(client: OkHttpClient) {
    private val compatible = OneApiGateways(client)
    private val probeClient = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(2500, TimeUnit.MILLISECONDS).build()
    private val usageClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private data class Detection(val supported: Boolean, val expiresAt: Long)
    private val detections = LinkedHashMap<String, Detection>()
    private val detectionLock = Mutex()
    suspend fun isSub2Api(setting: ProviderSetting, key: String = setting.gatewayApiKey(),
        logContext: me.rerere.common.android.BalanceLogContext? = null): Boolean =
        withContext(Dispatchers.IO) { detect(setting, key, logContext) }

    private suspend fun detect(setting: ProviderSetting, key: String, logContext: me.rerere.common.android.BalanceLogContext?): Boolean {
        if (setting is ProviderSetting.Google && (setting.vertexAI || setting.useInteractionsApi)) return false
        when (setting.gatewayType) {
            GatewayType.SUB2API -> return true
            GatewayType.GENERIC, GatewayType.NEWAPI, GatewayType.ONEAPI -> return false
            GatewayType.AUTO -> Unit
        }
        val url = sub2ApiUrl(setting.gatewayBaseUrl(), "sub2api/billing") ?: return false
        if (!key.isSingleCredential() || isOfficialHost(url.host)) return false
        val identity = gatewayHash("$url|$key")
        return detectionLock.withLock {
            val now = System.nanoTime()
            detections[identity]?.takeIf { it.expiresAt > now }?.let { return@withLock it.supported }
            val supported = try {
                probeClient.newCall(Request.Builder().url(url).header("Authorization", "Bearer $key")
                    .tag(me.rerere.common.android.BalanceLogContext::class.java, logContext).get().build())
                    .awaitAndUse { response ->
                        if (!response.isSuccessful) false else {
                            val body = response.peekBody(16 * 1024).string()
                            val obj = Json.parseToJsonElement(body) as? JsonObject
                            obj?.get("object")?.jsonPrimitive?.contentOrNull == "sub2api.key_billing" &&
                                obj["schema_version"]?.jsonPrimitive?.intOrNull == 1
                        }
                    }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            if (detections.size >= 128) detections.remove(detections.keys.first())
            val ttl = if (supported) TimeUnit.HOURS.toNanos(1) else TimeUnit.MINUTES.toNanos(5)
            detections[identity] = Detection(supported, System.nanoTime() + ttl)
            supported
        }
    }

    suspend fun resolve(setting: ProviderSetting, logContext: me.rerere.common.android.BalanceLogContext? = null): GatewayType {
        if (setting.gatewayType != GatewayType.AUTO) return setting.gatewayType
        val host = setting.gatewayBaseUrl().toHttpUrlOrNull()?.host ?: return GatewayType.GENERIC
        if (isOfficialHost(host)) return GatewayType.GENERIC
        return if (isSub2Api(setting, logContext = logContext)) GatewayType.SUB2API else compatible.identify(setting, logContext)
    }

    suspend fun fixedBalance(setting: ProviderSetting, logContext: me.rerere.common.android.BalanceLogContext = setting.balanceLogContext()): String? = when (val type = resolve(setting, logContext)) {
        GatewayType.SUB2API -> balance(setting, logContext)
        GatewayType.NEWAPI, GatewayType.ONEAPI -> compatible.balance(setting, type, logContext)
        else -> null
    }

    suspend fun prepare(setting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams): GatewayPreparation? {
        if (!params.model.isGeminiModel()) return null
        if (setting is ProviderSetting.Google && (setting.vertexAI || setting.useInteractionsApi)) return null
        val anchor = params.conversationKey?.takeIf(String::isNotBlank) ?: messages.firstOrNull { it.role == MessageRole.USER }?.id?.toString()
            ?: return null
        // The provider UI configures one credential. Never rotate keys or providers here.
        val key = setting.gatewayApiKey().takeIf(String::isNotBlank) ?: return null
        val type = resolve(setting)
        if (type !in setOf(GatewayType.SUB2API, GatewayType.NEWAPI, GatewayType.ONEAPI)) return null
        require(key.none { it.isWhitespace() || it == ',' }) { "请填写一个有效的 API 密钥" }
        val session = "rikkahub-" + gatewayHash("${setting.requestSessionScope(params.model)}|$anchor")
        val suppliedBody = params.customBody.lastOrNull { it.enabled && it.key.trim() == "prompt_cache_key" }
        val explicitSession = (suppliedBody?.value as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
            ?: params.customHeaders.firstOrNull { it.enabled && it.name.equals("session_id", true) }?.value?.takeIf(String::isNotBlank)
            ?: session
        val headers = if (type == GatewayType.SUB2API && setting is ProviderSetting.OpenAI && params.customHeaders.none {
                it.enabled && it.name.equals("session_id", ignoreCase = true)
            }) params.customHeaders + CustomHeader("session_id", explicitSession) else params.customHeaders
        val body = if (setting is ProviderSetting.OpenAI && type == GatewayType.SUB2API && suppliedBody == null)
            params.customBody + CustomBody("prompt_cache_key", JsonPrimitive(explicitSession)) else params.customBody
        val frameworkHeaders = if (type != GatewayType.SUB2API && params.customHeaders.none {
                it.enabled && it.name.equals("X-Rikka-Session", true)
            }) headers + CustomHeader("X-Rikka-Session", session) else headers
        return GatewayPreparation(key, params.copy(
            tools = params.tools.sortedBy { it.name }, customHeaders = frameworkHeaders, customBody = body,
        ), type)
    }

    suspend fun balance(setting: ProviderSetting, logContext: me.rerere.common.android.BalanceLogContext = setting.balanceLogContext()): String =
        withContext(Dispatchers.IO) { loadBalance(setting, logContext) }

    private suspend fun loadBalance(setting: ProviderSetting, logContext: me.rerere.common.android.BalanceLogContext): String {
        val key = setting.sub2ApiCredential()
        val url = sub2ApiUrl(setting.gatewayBaseUrl(), "usage") ?: error("无效的 Base URL")
        return usageClient.newCall(Request.Builder().url(url.newBuilder().addQueryParameter("days", "1").build())
            .header("Authorization", "Bearer $key").tag(me.rerere.common.android.BalanceLogContext::class.java, logContext)
            .get().build()).awaitAndUse { response ->
                check(response.isSuccessful) { "Sub2API 余额查询失败（HTTP ${response.code}）" }
                val text = response.peekBody(1024 * 1024 + 1).string()
                check(text.toByteArray(Charsets.UTF_8).size <= 1024 * 1024) { "Sub2API 余额响应过大" }
                formatSub2ApiBalance(Json.parseToJsonElement(text).jsonObject)
            }
    }

    private fun isOfficialHost(host: String): Boolean = host == "api.openai.com" || host == "api.anthropic.com" ||
        host == "generativelanguage.googleapis.com" || host == "aiplatform.googleapis.com" || host.endsWith(".aiplatform.googleapis.com")
}

internal fun formatSub2ApiBalance(body: JsonObject): String {
    check(body["isValid"]?.jsonPrimitive?.booleanOrNull == true) { "Sub2API 密钥不可用或返回了无效余额数据" }
    fun JsonObject.amount(key: String): BigDecimal? = (get(key) as? JsonPrimitive)?.contentOrNull?.toBigDecimalOrNull()
    fun money(value: BigDecimal) = "$" + value.setScale(2, RoundingMode.HALF_UP).toPlainString()
    fun JsonObject.remaining(): BigDecimal? = amount("remaining")
    return when (body["mode"]?.jsonPrimitive?.contentOrNull) {
        "quota_limited" -> {
            val quota = body["quota"] as? JsonObject
            val sections = mutableListOf<String>()
            (quota?.remaining() ?: body.remaining())?.let { sections += "密钥剩余 ${money(it)}" }
            (body["rate_limits"] as? JsonArray)?.forEach { raw ->
                val window = raw as? JsonObject ?: return@forEach
                val label = when (window["window"]?.jsonPrimitive?.contentOrNull) {
                    "5h" -> "5小时"; "1d" -> "日"; "7d" -> "周"; else -> return@forEach
                }
                window.remaining()?.let { sections += "$label ${money(it)}" }
            }
            check(sections.isNotEmpty()) { "Sub2API 未提供密钥剩余额度" }
            sections.joinToString(" · ")
        }
        "unrestricted" -> {
            val wallet = body.amount("balance")
            if (wallet != null) "钱包 ${money(wallet)}" else {
                val remaining = body.remaining() ?: error("Sub2API 未提供有效订阅剩余额度")
                if (remaining.compareTo(BigDecimal(-1)) == 0) "订阅不限额" else "订阅剩余 ${money(remaining)}"
            }
        }
        else -> error("无法识别 Sub2API 余额格式")
    }
}

/** Metadata for cache diagnosis. No prompts, binary media, keys or raw conversation IDs. */
internal fun sub2ApiCacheDiagnostics(setting: ProviderSetting, body: JsonObject): Map<String, String> {
    if (setting.gatewayType !in setOf(GatewayType.SUB2API, GatewayType.NEWAPI, GatewayType.ONEAPI)) return emptyMap()
    fun JsonElement.canonical(): JsonElement = when (this) {
        is JsonObject -> JsonObject(toSortedMap().mapValues { it.value.canonical() })
        is JsonArray -> JsonArray(map { it.canonical() })
        else -> this
    }
    fun hash(value: JsonElement?) = value?.let { gatewayHash(it.canonical().toString()) } ?: "absent"
    val messages = (body["messages"] ?: body["contents"] ?: body["input"]) as? JsonArray
    val system = body["systemInstruction"] ?: body["instructions"] ?: messages?.let { all ->
        JsonArray(all.filter { (it as? JsonObject)?.get("role")?.jsonPrimitive?.contentOrNull in setOf("system", "developer") })
    }
    val firstUser = messages?.firstOrNull { (it as? JsonObject)?.get("role")?.jsonPrimitive?.contentOrNull == "user" }
        ?.jsonObject?.let { it["parts"] ?: it["content"] }
    return mapOf(
        "gateway" to setting.gatewayType.name.lowercase(),
        "cache.optimization" to "stable session hint and tool order",
        "cache.tools.sha256" to hash(body["tools"]),
        "cache.system.sha256" to hash(system),
        "cache.firstUser.sha256" to hash(firstUser),
        "cache.session" to if (setting.gatewayType == GatewayType.SUB2API && setting is ProviderSetting.OpenAI) "explicit" else "requires gateway affinity rule",
        "cache.statistics" to if (setting.gatewayType == GatewayType.ONEAPI) "gateway may omit upstream cache usage" else "upstream usage when provided",
    )
}
