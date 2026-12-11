package me.rerere.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import me.rerere.common.android.BalanceLogContext
import me.rerere.common.http.awaitAndUse
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.math.BigDecimal
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Fixed, documented account endpoints. Credits are not converted to a currency. */
enum class SearchAccountProvider(val title: String, val baseUrl: String, val path: String, val consoleUrl: String) {
    TAVILY("Tavily", "https://api.tavily.com", "/usage", "https://app.tavily.com"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com", "/user/balance", "https://platform.deepseek.com/usage"),
    LINKUP("Linkup", "https://api.linkup.so", "/v1/credits/balance", "https://app.linkup.so"),
    FIRECRAWL("Firecrawl", "https://api.firecrawl.dev", "/v2/team/credit-usage", "https://www.firecrawl.dev/app"),
    BOCHA("博查", "https://api.bocha.cn", "/v1/fund/remaining", "https://bocha.cn"),
}

fun SearchServiceOptions.searchAccountProvider(): SearchAccountProvider? = when (this) {
    is SearchServiceOptions.TavilyOptions -> SearchAccountProvider.TAVILY
    is SearchServiceOptions.DeepSeekOptions -> SearchAccountProvider.DEEPSEEK
    is SearchServiceOptions.LinkUpOptions -> SearchAccountProvider.LINKUP
    is SearchServiceOptions.FirecrawlOptions -> SearchAccountProvider.FIRECRAWL
    is SearchServiceOptions.BochaOptions -> SearchAccountProvider.BOCHA
    else -> null
}

/** Never stringify credentials or randomly rotate a key while displaying its account. */
class SearchAccountConnection internal constructor(val provider: SearchAccountProvider, internal val apiKey: String) {
    val identity: String = provider.name + ":" + MessageDigest.getInstance("SHA-256")
        .digest(apiKey.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    override fun toString(): String = "SearchAccountConnection(provider=${provider.name}, apiKey=***)"
}

fun SearchServiceOptions.searchAccountConnections(): List<SearchAccountConnection> {
    val provider = searchAccountProvider() ?: return emptyList()
    val raw = when (this) {
        is SearchServiceOptions.TavilyOptions -> apiKey
        is SearchServiceOptions.DeepSeekOptions -> apiKey
        is SearchServiceOptions.LinkUpOptions -> apiKey
        is SearchServiceOptions.FirecrawlOptions -> apiKey
        is SearchServiceOptions.BochaOptions -> apiKey
        else -> return emptyList()
    }
    // Match the search providers' KeyRoulette separators, but query only the selected key.
    return raw.split(Regex("[\\s,]+")).filter(String::isNotBlank).distinct()
        .map { SearchAccountConnection(provider, it) }
}

data class SearchAccountMetric(val label: String, val value: String)

enum class SearchAccountError(val message: String) {
    AUTH("查询鉴权失败，请检查搜索 API 密钥及其账户权限。"),
    EXHAUSTED("服务返回额度不足，请到控制台确认账户状态。"),
    RATE_LIMIT("查询被限流，请稍后再试。"),
    UNAVAILABLE("账户查询接口当前不可用，请到控制台查看。"),
    RESPONSE("无法识别账户查询结果，请前往官方控制台查看。"),
    NETWORK("账户查询未完成，请检查网络后重试。"),
    SERVER("账户服务暂时异常，请稍后重试。"),
}

sealed interface SearchAccountResult {
    data class Success(val metrics: List<SearchAccountMetric>) : SearchAccountResult
    data class Failure(val error: SearchAccountError, val status: Int? = null) : SearchAccountResult
}

/** On-demand only: no polling, no search request to probe a balance, no credential persistence. */
class SearchAccountService(
    client: OkHttpClient,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build()
    private val mutex = Mutex()
    private data class Cached(val result: SearchAccountResult, val expiresAt: Long, val refreshAt: Long)
    private data class Fetched(val result: SearchAccountResult, val retryDelay: Long = MIN_REFRESH_MILLIS)
    private val cache = LinkedHashMap<String, Cached>()
    private val pending = mutableMapOf<String, CompletableDeferred<SearchAccountResult>>()

    suspend fun cached(connection: SearchAccountConnection): SearchAccountResult? = mutex.withLock {
        cache[connection.identity]?.takeIf { clock() < it.expiresAt }?.result
    }

    suspend fun query(connection: SearchAccountConnection, refresh: Boolean = false): SearchAccountResult {
        var owner = false
        val deferred = mutex.withLock {
            val now = clock()
            cache[connection.identity]?.let { entry ->
                if (now < entry.refreshAt || (!refresh && now < entry.expiresAt)) return entry.result
            }
            pending[connection.identity] ?: CompletableDeferred<SearchAccountResult>().also {
                pending[connection.identity] = it
                owner = true
            }
        }
        if (!owner) return deferred.await()
        try {
            val fetched = fetch(connection)
            mutex.withLock {
                val now = clock()
                val ttl = if (fetched.result is SearchAccountResult.Success) CACHE_MILLIS else fetched.retryDelay
                cache.remove(connection.identity)
                cache[connection.identity] = Cached(fetched.result, now + ttl, now + fetched.retryDelay)
                while (cache.size > 64) cache.remove(cache.keys.first())
                pending.remove(connection.identity)
                deferred.complete(fetched.result)
            }
            return fetched.result
        } finally {
            // Cancellation must release followers too; never cache a cancelled request as a failure.
            withContext(NonCancellable) {
                mutex.withLock {
                    if (pending[connection.identity] === deferred) {
                        pending.remove(connection.identity)
                        deferred.cancel()
                    }
                }
            }
        }
    }

    private suspend fun fetch(connection: SearchAccountConnection): Fetched = withContext(Dispatchers.IO) {
        val provider = connection.provider
        if (connection.apiKey.isEmpty() || connection.apiKey.length > 4096 || connection.apiKey.any { it !in '!'..'~' }) {
            return@withContext Fetched(SearchAccountResult.Failure(SearchAccountError.AUTH))
        }
        val request = Request.Builder().url(provider.baseUrl + provider.path)
            .header("Authorization", "Bearer ${connection.apiKey}").header("Accept", "application/json")
            .tag(BalanceLogContext::class.java, BalanceLogContext(provider.baseUrl, "${provider.title} 搜索服务"))
            .build()
        try {
            http.newCall(request).awaitAndUse { response ->
                if (!response.isSuccessful) {
                    val kind = when (response.code) {
                        401, 403 -> SearchAccountError.AUTH
                        402 -> SearchAccountError.EXHAUSTED
                        429 -> SearchAccountError.RATE_LIMIT
                        301, 302, 303, 307, 308, 404, 405 -> SearchAccountError.UNAVAILABLE
                        else -> SearchAccountError.SERVER
                    }
                    val retry = if (response.code == 429) searchAccountRetryDelay(response.header("Retry-After")) else MIN_REFRESH_MILLIS
                    return@awaitAndUse Fetched(SearchAccountResult.Failure(kind, response.code), retry)
                }
                val bytes = response.peekBody(MAX_BODY_BYTES + 1).bytes()
                if (bytes.size > MAX_BODY_BYTES) return@awaitAndUse Fetched(SearchAccountResult.Failure(SearchAccountError.RESPONSE))
                val metrics = try {
                    parseSearchAccount(provider, Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject)
                } catch (_: Exception) {
                    return@awaitAndUse Fetched(SearchAccountResult.Failure(SearchAccountError.RESPONSE))
                }
                Fetched(SearchAccountResult.Success(metrics))
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: IOException) {
            Fetched(SearchAccountResult.Failure(SearchAccountError.NETWORK))
        } catch (_: Exception) {
            // A failed account request must not crash the settings screen or expose reflected secrets.
            Fetched(SearchAccountResult.Failure(SearchAccountError.NETWORK))
        }
    }

    companion object {
        const val CACHE_MILLIS = 5 * 60 * 1000L
        const val MIN_REFRESH_MILLIS = 60 * 1000L
        private const val MAX_BODY_BYTES = 256 * 1024L
    }
}

internal fun searchAccountRetryDelay(value: String?, wallTime: Long = System.currentTimeMillis()): Long {
    val numeric = value?.trim()?.toLongOrNull()
    if (numeric != null) return numeric.coerceIn(60, 86400).times(1000)
    val timestamp = value?.takeIf { it.length <= 64 }?.let {
        runCatching {
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
                isLenient = false
            }.parse(it)?.time
        }.getOrNull()
    }
    return timestamp?.let { (it - wallTime).coerceIn(SearchAccountService.MIN_REFRESH_MILLIS, 86400_000) }
        ?: SearchAccountService.MIN_REFRESH_MILLIS
}

internal fun parseSearchAccount(provider: SearchAccountProvider, body: JsonObject): List<SearchAccountMetric> {
    check(body["error"] == null || body["error"] == JsonNull)
    check(body["success"] != JsonPrimitive(false))
    fun JsonObject.number(key: String): BigDecimal {
        val text = (get(key) as? JsonPrimitive)?.contentOrNull ?: error("Missing amount")
        require(text.length <= 100)
        return (text.toBigDecimalOrNull() ?: error("Invalid amount")).also {
            require(it.precision() <= 40 && kotlin.math.abs(it.scale().toLong()) <= 16)
        }
    }
    fun show(amount: BigDecimal, unit: String) = amount.stripTrailingZeros().toPlainString() + " " + unit
    fun JsonObject.section(key: String) = get(key) as? JsonObject ?: error("Missing section")
    return buildList {
        when (provider) {
            SearchAccountProvider.TAVILY -> {
                val account = body["account"] as? JsonObject
                if (account != null && account["plan_usage"] != null && account["plan_usage"] != JsonNull) {
                    val used = account.number("plan_usage")
                    val limit = account["plan_limit"]?.takeUnless { it == JsonNull }?.let { account.number("plan_limit") }
                    if (limit != null) {
                        add(SearchAccountMetric("账户套餐剩余额度", show((limit - used).max(BigDecimal.ZERO), "credits")))
                    }
                    add(SearchAccountMetric("账户套餐已用 / 上限", show(used, "credits") +
                        (limit?.let { " / " + show(it, "credits") } ?: " / 未返回上限")))
                }
                val key = body["key"] as? JsonObject
                if (key != null && key["usage"] != null) {
                    val used = key.number("usage")
                    val limit = key["limit"]?.takeUnless { it == JsonNull }?.let { key.number("limit") }
                    add(SearchAccountMetric("当前密钥已用 / 上限", show(used, "credits") +
                        when {
                            limit != null -> " / " + show(limit, "credits")
                            key["limit"] == JsonNull -> " / 未设密钥上限（仍受账户额度约束）"
                            else -> " / 未返回上限"
                        }))
                }
                if (account != null && account["paygo_usage"] != null && account["paygo_usage"] != JsonNull) {
                    add(SearchAccountMetric("账户按量已用", show(account.number("paygo_usage"), "credits")))
                    if (account["paygo_limit"] != null && account["paygo_limit"] != JsonNull) {
                        add(SearchAccountMetric("账户按量上限", show(account.number("paygo_limit"), "credits")))
                    }
                }
            }
            SearchAccountProvider.DEEPSEEK -> {
                val rows = body["balance_infos"] as? JsonArray ?: error("Missing wallets")
                rows.forEach { element ->
                    val wallet = element.jsonObject
                    val currency = wallet["currency"]?.jsonPrimitive?.content ?: error("Missing currency")
                    require(currency in setOf("CNY", "USD"))
                    add(SearchAccountMetric("钱包可用余额", show(wallet.number("total_balance"), currency)))
                }
                if (body["is_available"] == JsonPrimitive(false)) add(SearchAccountMetric("账户状态", "当前不可用于 API 调用"))
            }
            SearchAccountProvider.LINKUP -> add(SearchAccountMetric("账户剩余额度", show(body.number("balance"), "credits")))
            SearchAccountProvider.FIRECRAWL -> {
                check(body["success"] == JsonPrimitive(true))
                val data = body.section("data")
                add(SearchAccountMetric("团队剩余额度", show(data.number("remainingCredits"), "credits")))
                if (data["planCredits"] != null) add(SearchAccountMetric("团队计划额度", show(data.number("planCredits"), "credits")))
            }
            SearchAccountProvider.BOCHA -> {
                check(body["success"] == JsonPrimitive(true))
                add(SearchAccountMetric("账户可用余额", show(body.section("data").number("remaining"), "CNY")))
            }
        }
    }.also { require(it.isNotEmpty()) }
}
