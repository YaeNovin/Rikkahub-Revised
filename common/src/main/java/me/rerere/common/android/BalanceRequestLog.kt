package me.rerere.common.android

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val BALANCE_LOG_RETENTION_MILLIS: Long = 36L * 60 * 60 * 1000

/** Local request tag, never sent as an HTTP header. Contains no account or credential identity. */
@Serializable
data class BalanceLogContext(val baseUrl: String, val provider: String = "")

/** Merge API protocol suffixes while keeping independent reverse-proxy mounts separate. */
fun normalizeBalanceLogBaseUrl(value: String): String {
    val url = value.trim().toHttpUrlOrNull() ?: return ""
    val path = url.encodedPath.trimEnd('/').removeSuffix("/v1beta/openai")
        .removeSuffix("/v1beta").removeSuffix("/v1")
    return url.newBuilder().username("").password("").query(null).fragment(null)
        .encodedPath(path.ifEmpty { "/" }).build().toString().trimEnd('/')
}

fun LogEntry.isBalanceRequest(): Boolean = when (this) {
    is LogEntry.ProviderRequestLog -> operation in setOf("BALANCE", "BALANCE_QUERY")
    is LogEntry.RequestLog -> balance != null || tag in setOf("BALANCE", "BALANCE_QUERY") ||
        // Only known read-only balance routes can be recovered from legacy untagged records.
        (method.equals("GET", true) && url.toHttpUrlOrNull()?.encodedPath?.trimEnd('/')?.let { path ->
            LEGACY_BALANCE_PATHS.any(path::endsWith)
        } == true)
    else -> false
}

fun LogEntry.balanceLogBaseUrl(): String = when (this) {
    is LogEntry.RequestLog -> normalizeBalanceLogBaseUrl(balance?.baseUrl ?: balanceRequestOrigin(url))
    is LogEntry.ProviderRequestLog -> normalizeBalanceLogBaseUrl(parameters["balance.base_url"] ?: endpointOrigin ?: balanceRequestOrigin(url.orEmpty()))
    else -> ""
}

private fun balanceRequestOrigin(url: String): String = url.toHttpUrlOrNull()?.newBuilder()
    ?.encodedPath("/")?.query(null)?.fragment(null)?.build()?.toString().orEmpty()

fun LogEntry.isExpiredBalanceLog(now: Long = System.currentTimeMillis()): Boolean =
    isBalanceRequest() && timestamp <= now - BALANCE_LOG_RETENTION_MILLIS

private val LEGACY_BALANCE_PATHS = setOf(
    "/user/balance", "/users/me/balance", "/user/info", "/credits", "/accounts", "/v3/user/balance",
    "/platform/balance", "/api/user/self", "/api/usage/token", "/v1/usage", "/v1/sub2api/billing",
    "/dashboard/billing/subscription", "/dashboard/billing/usage",
)
