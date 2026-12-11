package me.rerere.ai.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import me.rerere.common.android.BalanceLogContext
import me.rerere.common.http.awaitAndUse
import me.rerere.common.http.evaluateJsonExprStrict
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.TimeUnit

/** Declarative request + existing JSON expressions, independent of chat protocol. */
class BalanceQueryService(private val client: OkHttpClient, private val gateways: Sub2ApiGateway = Sub2ApiGateway(client)) {
    suspend fun query(setting: ProviderSetting): String = withContext(Dispatchers.IO) {
        val option = setting.balanceOption
        val logContext = setting.balanceLogContext()
        val effective = setting.withBalanceConnection(option)
        val base = checkedBalanceUrl(effective.gatewayBaseUrl())
        val configured = option.queryType.balanceQuerySelection()
        val automatic = detectBalanceQueryType(base.host)
        val legacyPreset = when (automatic) {
            BalanceQueryType.DEEPSEEK -> option.apiPath == "/user/balance" && option.resultPath == "balance_infos[0].total_balance"
            BalanceQueryType.SILICONFLOW -> option.apiPath == "/user/info" && option.resultPath == "data.totalBalance"
            BalanceQueryType.MOONSHOT -> option.apiPath == "/users/me/balance" && option.resultPath == "data.available_balance"
            BalanceQueryType.OPENROUTER -> option.apiPath == "/credits" && option.resultPath.replace(" ", "") == "data.total_credits-data.total_usage"
            else -> false
        }
        val hasCustomRequest = (!legacyPreset && (option.apiPath != "/credits" || option.resultPath != "data.total_usage")) ||
            option.method != "GET" || option.headers.isNotEmpty() || option.requestBody != "{}"
        if (configured == BalanceQueryType.AUTO && automatic?.isModelProviderBalance() != true && effective.gatewayType !in setOf(GatewayType.AUTO, GatewayType.GENERIC)) {
            gateways.fixedBalance(effective, logContext)?.let { return@withContext it }
        }
        // AUTO follows official model-provider URLs; explicit CUSTOM keeps manual requests available.
        // Non-standard legacy requests on other endpoints retain their previous behavior.
        val type = if (configured == BalanceQueryType.AUTO) {
            if (automatic?.isModelProviderBalance() == true) automatic
            else if (hasCustomRequest) BalanceQueryType.CUSTOM else automatic ?: BalanceQueryType.AUTO
        } else configured
        if (type == BalanceQueryType.AUTO) {
            gateways.fixedBalance(effective, logContext)?.let { return@withContext it }
        }
        val key = effective.gatewayApiKey()
        val token = if (type == BalanceQueryType.NEWAPI_ACCOUNT) option.accessToken.trim() else key
        require(type in setOf(BalanceQueryType.CUSTOM, BalanceQueryType.AUTO) || token.isNotBlank()) { "请填写查询密钥" }
        require(token.none { it == '\r' || it == '\n' }) { "查询凭据不可包含换行符" }
        val url = when (type) {
            BalanceQueryType.DEEPSEEK -> base.newBuilder().encodedPath("/user/balance").build()
            BalanceQueryType.SILICONFLOW -> base.newBuilder().encodedPath("/v1/user/info").build()
            BalanceQueryType.OPENROUTER -> base.newBuilder().encodedPath("/api/v1/credits").build()
            BalanceQueryType.MOONSHOT -> base.newBuilder().encodedPath("/v1/users/me/balance").build()
            BalanceQueryType.STEPFUN -> base.newBuilder().encodedPath("/v1/accounts").build()
            BalanceQueryType.NOVITA -> base.newBuilder().encodedPath("/v3/user/balance").build()
            BalanceQueryType.MIMO -> base.newBuilder().encodedPath("/v1/platform/balance").build()
            BalanceQueryType.NEWAPI_ACCOUNT -> oneApiUrl(base.toString(), "api/user/self") ?: error("无效的查询地址")
            else -> customBalanceUrl(base, option.apiPath)
        }
        val variables = mapOf("apiKey" to key, "accessToken" to option.accessToken, "userId" to option.userId, "baseUrl" to base.toString().trimEnd('/'))
        fun expand(value: String): String = Regex("\\{\\{(apiKey|accessToken|userId|baseUrl)\\}\\}").replace(value) { variables.getValue(it.groupValues[1]) }
        val builder = Request.Builder().url(url).header("Accept", "application/json")
            .tag(BalanceLogContext::class.java, logContext)
        if (token.isNotBlank()) builder.header("Authorization", "Bearer $token")
        if (type == BalanceQueryType.NEWAPI_ACCOUNT) {
            require(token.isNotBlank() && option.userId.isNotBlank()) { "账户余额需要访问令牌和用户 ID；推理 API Key 与访问令牌不同" }
            builder.header("New-Api-User", option.userId.trim())
        }
        if (type == BalanceQueryType.CUSTOM || type == BalanceQueryType.AUTO) {
            option.headers.filter { it.enabled }.forEach { header ->
                require(header.name.lowercase() !in setOf("host", "content-length", "transfer-encoding", "connection")) { "不支持覆盖传输控制请求头" }
                val value = expand(header.value)
                require(header.name.none { it <= ' ' || it >= '\u007f' } && value.none { it == '\r' || it == '\n' }) { "查询请求头含无效字符" }
                if (value.isBlank()) builder.removeHeader(header.name) else builder.header(header.name, value)
            }
            val method = option.method.uppercase()
            require(method == "GET" || method == "POST") { "余额查询仅支持 GET 或 POST" }
            if (method == "POST") {
                // Substitute string values after JSON parsing; credentials cannot break JSON quoting.
                fun substitute(value: JsonElement): JsonElement = when (value) {
                    is JsonObject -> JsonObject(value.mapValues { substitute(it.value) })
                    is JsonArray -> JsonArray(value.map(::substitute))
                    is JsonPrimitive -> if (value.isString) JsonPrimitive(expand(value.content)) else value
                }
                val parsed = runCatching { Json.parseToJsonElement(option.requestBody) }.getOrElse { error("POST 请求体必须为有效 JSON") }
                val body = substitute(parsed)
                builder.post(body.toString().toRequestBody("application/json".toMediaType()))
            }
        }
        val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
            .callTimeout(option.timeoutSeconds.coerceIn(3, 60).toLong(), TimeUnit.SECONDS).build()
        val body = try {
            http.newCall(builder.build()).awaitAndUse { response ->
                if (!response.isSuccessful) throw ProviderRequestException(response.code, null, when (response.code) {
                    401, 403 -> "余额查询鉴权失败（HTTP ${response.code}），请检查查询凭据和权限"
                    429 -> "余额查询被限流（HTTP 429），请稍后重试"
                    404, 405 -> "余额接口不可用（HTTP ${response.code}），可更换查询模板或自定义路径"
                    else -> "余额查询失败（HTTP ${response.code}）"
                })
                val bytes = response.peekBody(1024 * 1024 + 1).bytes()
                check(bytes.size <= 1024 * 1024) { "余额响应过大" }
                runCatching { Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject }.getOrNull() ?: error("余额响应不是有效 JSON 对象")
            }
        } catch (error: ProviderRequestException) {
            // Old/private gateways can hide /api/status. Only endpoint absence permits this fallback.
            if (type == BalanceQueryType.AUTO && error.statusCode in setOf(404, 405)) {
                return@withContext OneApiGateways(client).balance(effective, GatewayType.NEWAPI, logContext)
            }
            throw error
        }
        check(body["error"] == null || body["error"] == JsonNull) { "余额接口返回业务错误，请检查查询凭据、模板和权限" }
        check(body["success"] != JsonPrimitive(false) && body["code"] != JsonPrimitive(false)) { "余额接口返回业务失败" }
        formatBalanceQuery(type, body, base.host, option)
    }
}

private fun ProviderSetting.withBalanceConnection(option: BalanceOption): ProviderSetting = when (this) {
    is ProviderSetting.OpenAI -> copy(baseUrl = option.baseUrl.ifBlank { baseUrl }, apiKey = option.apiKey.ifBlank { apiKey })
    is ProviderSetting.Google -> copy(baseUrl = option.baseUrl.ifBlank { baseUrl }, apiKey = option.apiKey.ifBlank { apiKey })
    is ProviderSetting.Claude -> copy(baseUrl = option.baseUrl.ifBlank { baseUrl }, apiKey = option.apiKey.ifBlank { apiKey })
}

internal fun checkedBalanceUrl(raw: String): HttpUrl {
    val url = raw.trim().toHttpUrlOrNull() ?: error("无效的余额查询地址")
    require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) { "查询 Base URL 不可含内嵌凭据、查询串或片段" }
    require(url.isHttps || url.host in setOf("127.0.0.1", "localhost", "::1")) { "余额查询地址需使用 HTTPS（本机测试除外）" }
    return url
}

internal fun customBalanceUrl(base: HttpUrl, path: String): HttpUrl {
    val absolute = path.toHttpUrlOrNull()
    val target = if (absolute != null) absolute else {
        require(path.startsWith('/') && !path.startsWith("//") && !path.contains('\\')) { "请填写以 / 开头的查询路径或同源完整 URL" }
        // Preserve the legacy append-to-Base-URL contract; full URLs choose an explicit root path.
        (base.toString().trimEnd('/') + path).toHttpUrlOrNull() ?: error("无效的余额接口路径")
    }
    require(target.scheme == base.scheme && target.host == base.host && target.port == base.port &&
        target.username.isEmpty() && target.password.isEmpty() && target.fragment == null) { "余额接口必须与查询 Base URL 同源；跨域控制台请单独填写查询 Base URL" }
    return target
}

fun detectBalanceQueryType(host: String): BalanceQueryType? = when (host.lowercase().trimEnd('.')) {
    "api.deepseek.com" -> BalanceQueryType.DEEPSEEK
    "api.siliconflow.cn", "api.siliconflow.com" -> BalanceQueryType.SILICONFLOW
    "openrouter.ai" -> BalanceQueryType.OPENROUTER
    "api.moonshot.cn", "api.moonshot.ai" -> BalanceQueryType.MOONSHOT
    "api.stepfun.ai", "api.stepfun.com" -> BalanceQueryType.STEPFUN
    "api.novita.ai" -> BalanceQueryType.NOVITA
    "api.xiaomimimo.com" -> BalanceQueryType.MIMO
    else -> null
}

internal fun formatBalanceQuery(type: BalanceQueryType, body: JsonObject, host: String, option: BalanceOption): String {
    fun JsonObject.amount(key: String): BigDecimal = (get(key) as? JsonPrimitive)?.contentOrNull?.toBigDecimalOrNull()
        ?.takeIf { it.precision() <= 100 && kotlin.math.abs(it.scale().toLong()) <= 100 } ?: error("余额响应缺少有效的 $key 字段")
    fun show(value: BigDecimal, unit: String) = value.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + if (unit.isBlank()) "" else " $unit"
    val data = body["data"] as? JsonObject ?: body
    val normalizedHost = host.lowercase().trimEnd('.')
    return when (type) {
        BalanceQueryType.DEEPSEEK, BalanceQueryType.MIMO -> {
            val rows = (body["balance_infos"] as? JsonArray)?.map { item ->
                val row = item.jsonObject
                val amount = if (type == BalanceQueryType.DEEPSEEK) row.amount("total_balance") else row.amount("total_available") - row.amount("frozen_balance")
                amount to ((row["currency"] as? JsonPrimitive)?.contentOrNull ?: error("余额响应未注明币种"))
            }?.takeIf { it.isNotEmpty() } ?: error("余额响应未提供钱包")
            rows.filter { it.first > BigDecimal.ZERO || rows.none { r -> r.first > BigDecimal.ZERO } }.joinToString(" · ") { show(it.first, it.second) }
        }
        BalanceQueryType.SILICONFLOW -> show(data.amount("totalBalance"), when (normalizedHost) {
            "api.siliconflow.cn" -> "CNY"; "api.siliconflow.com" -> "USD"; else -> option.unit
        })
        BalanceQueryType.OPENROUTER -> show(data.amount("total_credits") - data.amount("total_usage"), "USD")
        BalanceQueryType.MOONSHOT -> show(data.amount("available_balance"), when (normalizedHost) {
            "api.moonshot.cn" -> "CNY"; "api.moonshot.ai" -> "USD"; else -> option.unit
        })
        BalanceQueryType.STEPFUN -> show(body.amount("balance"), "CNY")
        BalanceQueryType.NOVITA -> show(body.amount("availableBalance").divide(BigDecimal(10000)), "USD")
        BalanceQueryType.NEWAPI_ACCOUNT -> {
            check(body["success"] == JsonPrimitive(true)) { "账户余额查询失败" }
            "账户剩余 " + show(data.amount("quota"), "quota")
        }
        else -> {
            val result = evaluateJsonExprStrict(option.resultPath, body)
            check(result.isNotBlank()) { "未提取到余额，请检查 JSON 提取表达式" }
            val amount = result.toBigDecimalOrNull()
            if (amount != null) show(amount, option.unit) else result.take(1024)
        }
    }
}
