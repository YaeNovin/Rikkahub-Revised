package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Converts local tool failures into a small, model-readable contract.
 *
 * Tool failures used to include a complete stack trace in the conversation. Apart
 * from consuming context, that exposed implementation details and made ordinary
 * validation failures look like unrecoverable IllegalStateException crashes.
 */
internal fun toolExecutionError(toolName: String, throwable: Throwable): String {
    val root = throwable.rootCause()
    val message = root.message.orEmpty().trim()
    val lower = message.lowercase()
    val statusCode = Regex("(?:\\bHTTP\\s*|#|\\b(?:status(?:\\s+code)?|code)\\s*[:=]?\\s*)([1-5]\\d{2})\\b", RegexOption.IGNORE_CASE)
        .find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val (code, retryable) = when {
        root is SocketTimeoutException || lower.contains("timeout") -> "timeout" to true
        statusCode == 429 || lower.contains("rate limit") || lower.contains("too many requests") -> "rate_limited" to true
        statusCode != null && statusCode in 500..599 -> "upstream_error" to true
        statusCode != null && statusCode in 400..499 -> "provider_error" to false
        root is IOException || lower.contains("connection") || lower.contains("network") -> "network_error" to true
        root is IllegalArgumentException -> "invalid_arguments" to false
        root is IllegalStateException -> "invalid_state" to false
        root is UnsupportedOperationException -> "unsupported" to false
        else -> "tool_error" to false
    }
    val safeMessage = redactToolError(message).ifBlank { root.javaClass.simpleName }
    return buildJsonObject {
        put("status", "error")
        put("tool", toolName)
        put("code", code)
        put("retryable", retryable)
        put("error", safeMessage)
        if (retryable) put("help", "Retry only when the error is transient; correct arguments or provider settings first for validation errors.")
    }.toString()
}

private fun Throwable.rootCause(): Throwable {
    var current = this
    val seen = HashSet<Throwable>()
    while (current.cause != null && seen.add(current)) current = current.cause!!
    return current
}

private fun redactToolError(value: String): String = value
    .replace(Regex("(?i)(api[-_ ]?key|authorization|bearer|token|password)\\s*[:=]\\s*[^\\s,;}'\\\"]+"), "$1=[redacted]")
    .replace(Regex("https?://[^\\s\\\"'<>]+", RegexOption.IGNORE_CASE), "[url]")
    .replace(Regex("[\\r\\n\\t]+"), " ")
    .trim()
    .take(500)
