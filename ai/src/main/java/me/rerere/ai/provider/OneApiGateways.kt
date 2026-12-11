package me.rerere.ai.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import me.rerere.common.android.BalanceLogContext
import me.rerere.common.http.awaitAndUse
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.TimeUnit

/** Public status identification and inference-key billing only. No dashboard login or admin API. */
class OneApiGateways(client: OkHttpClient) {
    private val statusClient = client.newBuilder().followRedirects(false).followSslRedirects(false).callTimeout(2500, TimeUnit.MILLISECONDS).build()
    private val balanceClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private data class Status(val data: JsonObject?, val expires: Long)
    private val statuses = LinkedHashMap<String, Status>(16, .75f, true)

    suspend fun status(setting: ProviderSetting, logContext: BalanceLogContext? = null): JsonObject? = withContext(Dispatchers.IO) {
        val identity = setting.connectionCacheIdentity()
        synchronized(statuses) { statuses[identity]?.takeIf { it.expires > System.nanoTime() } }?.let { return@withContext it.data }
        val url = oneApiUrl(setting.gatewayBaseUrl(), "api/status") ?: return@withContext null
        val data = try {
            statusClient.newCall(Request.Builder().url(url).tag(BalanceLogContext::class.java, logContext).get().build()).awaitAndUse { response ->
                if (!response.isSuccessful) null else {
                    val root = Json.parseToJsonElement(response.peekBody(128 * 1024).string()) as? JsonObject
                    (root?.get("data") as? JsonObject)?.takeIf { root["success"] == JsonPrimitive(true) &&
                        it.decimal("quota_per_unit")?.let { value -> value > BigDecimal.ZERO } == true &&
                        (it["version"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true &&
                        (it["system_name"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true }
                }
            }
        } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }
        synchronized(statuses) {
            statuses[identity] = Status(data, System.nanoTime() + TimeUnit.MINUTES.toNanos(5))
            if (statuses.size > 128) statuses.remove(statuses.keys.first())
        }
        data
    }

    suspend fun identify(setting: ProviderSetting, logContext: BalanceLogContext? = null): GatewayType {
        val data = status(setting, logContext) ?: return GatewayType.GENERIC
        return when {
            (data["quota_display_type"] as? JsonPrimitive)?.contentOrNull in setOf("USD", "CNY", "TOKENS", "CUSTOM") -> GatewayType.NEWAPI
            data["display_in_currency"] is JsonPrimitive && (data["display_in_currency"] as JsonPrimitive).booleanOrNull != null -> GatewayType.ONEAPI
            else -> GatewayType.GENERIC
        }
    }

    suspend fun balance(setting: ProviderSetting, type: GatewayType, logContext: BalanceLogContext = setting.balanceLogContext()): String = withContext(Dispatchers.IO) {
        require(type == GatewayType.NEWAPI || type == GatewayType.ONEAPI) { "不支持的额度查询类型" }
        val key = setting.gatewayApiKey()
        require(key.isNotBlank() && key.none { it.isWhitespace() || it == ',' }) { "请填写一个有效的 API 密钥" }
        val status = status(setting, logContext)
        if (type == GatewayType.NEWAPI) {
            try { formatNewApiBalance(get(setting, "api/usage/token/", key, logContext), status) }
            catch (error: ProviderRequestException) {
                if (error.statusCode !in setOf(404, 405)) throw error
                balance(setting, GatewayType.ONEAPI, logContext)
            }
        } else {
            val grant = get(setting, "dashboard/billing/subscription", key, logContext)
            check(grant["object"] == JsonPrimitive("billing_subscription")) { "无法识别 OneAPI Billing 余额格式" }
            if (grant.decimal("hard_limit_usd")?.compareTo(BigDecimal("100000000")) == 0) "站点展示：不限额"
            else formatOneApiBalance(grant, get(setting, "dashboard/billing/usage", key, logContext), status)
        }
    }

    private suspend fun get(setting: ProviderSetting, path: String, key: String, logContext: BalanceLogContext): JsonObject {
        val url = oneApiUrl(setting.gatewayBaseUrl(), path) ?: error("无效的 Base URL")
        return balanceClient.newCall(Request.Builder().url(url).header("Authorization", "Bearer $key")
            .tag(BalanceLogContext::class.java, logContext).get().build()).awaitAndUse { response ->
            if (!response.isSuccessful) throw ProviderRequestException(response.code, null, when (response.code) {
                401, 403 -> "余额查询鉴权失败（HTTP ${response.code}），请检查当前 API 密钥与查询权限"
                429 -> "余额查询受到站点限流（HTTP 429），请稍后重试"
                else -> "余额查询失败（HTTP ${response.code}）"
            })
            val raw = response.peekBody(1024 * 1024 + 1).bytes()
            check(raw.size <= 1024 * 1024) { "余额响应过大" }
            val body = Json.parseToJsonElement(raw.toString(Charsets.UTF_8)) as? JsonObject ?: error("余额响应不是 JSON 对象")
            check(body["error"] == null && body["success"] != JsonPrimitive(false) && body["code"] != JsonPrimitive(false)) {
                "站点未返回有效余额，可能是密钥无效或查询权限不足"
            }
            body
        }
    }
}

/** Resolve at the configured origin and preserve reverse-proxy mount points. */
internal fun oneApiUrl(baseUrl: String, path: String): HttpUrl? {
    val url = baseUrl.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) return null
    val prefix = url.encodedPath.trimEnd('/').removeSuffix("/v1beta/openai").removeSuffix("/v1beta").removeSuffix("/v1")
    return url.newBuilder().encodedPath("$prefix/${path.trimStart('/')}").build()
}

private fun JsonObject.decimal(key: String): BigDecimal? = (get(key) as? JsonPrimitive)?.contentOrNull?.toBigDecimalOrNull()
private fun BigDecimal.shown(): String = setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

internal fun formatNewApiBalance(body: JsonObject, status: JsonObject?, nowSeconds: Long = System.currentTimeMillis() / 1000): String {
    val data = body["data"] as? JsonObject ?: error("NewAPI 未提供密钥额度")
    check((body["code"] == JsonPrimitive(true) || body["success"] == JsonPrimitive(true)) && data["object"] == JsonPrimitive("token_usage")) { "无法识别 NewAPI 余额格式" }
    val unlimited = (data["unlimited_quota"] as? JsonPrimitive)?.booleanOrNull ?: error("NewAPI 未提供额度类型")
    val unit = status?.decimal("quota_per_unit")?.takeIf { it > BigDecimal.ZERO }
    val usd = status?.get("quota_display_type") == JsonPrimitive("USD") && unit != null
    fun value(raw: BigDecimal): String = if (usd) "$" + raw.divide(unit, 6, RoundingMode.HALF_UP).shown() else raw.shown() + " quota"
    val parts = mutableListOf(if (unlimited) "密钥不限额" else "密钥剩余 " + value(data.decimal("total_available") ?: error("NewAPI 未提供密钥剩余额度")))
    (data["user_quota"] as? JsonObject)?.decimal("total_available")?.let { parts += "账户剩余 ${value(it)}" }
    (data["expires_at"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 && it <= nowSeconds }?.let { parts += "密钥已过期" }
    return parts.joinToString(" · ")
}

internal fun formatOneApiBalance(grant: JsonObject, usage: JsonObject, status: JsonObject?): String {
    check(grant["object"] == JsonPrimitive("billing_subscription") && usage["object"] == JsonPrimitive("list") &&
        grant["error"] == null && usage["error"] == null) { "无法识别 OneAPI Billing 余额格式" }
    val total = grant.decimal("hard_limit_usd") ?: error("站点未提供总额度")
    if (total.compareTo(BigDecimal("100000000")) == 0) return "站点展示：不限额"
    val used = usage.decimal("total_usage")?.divide(BigDecimal(100)) ?: error("站点未提供已用额度")
    val suffix = when (status?.get("display_in_currency")) {
        JsonPrimitive(false) -> "额度"
        JsonPrimitive(true) -> "金额（单位以站点为准）"
        else -> "展示额度（单位未知）"
    }
    return "站点剩余$suffix ${(total - used).shown()}"
}
