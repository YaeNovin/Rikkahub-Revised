package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import me.rerere.ai.provider.ProviderRequestDiagnostics
import me.rerere.common.android.LogEntry
import me.rerere.common.android.Logging
import me.rerere.common.android.BalanceLogContext
import me.rerere.common.android.extractErrorReason
import me.rerere.rikkahub.utils.JsonInstantPretty
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.RequestBody
import okhttp3.Response
import okio.Buffer
import okio.ForwardingSink
import okio.buffer

private const val MAX_LOGGED_ERROR_REASON_CHARS = 2_048
private const val REDACTED = "[REDACTED]"

class RequestLoggingInterceptor(
    private val requestStatisticsRecorder: RequestStatisticsRecorder? = null,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val diagnostics = request.tag(ProviderRequestDiagnostics::class.java)
        val balance = request.tag(BalanceLogContext::class.java)
        val recordHttpRequest = Logging.isRequestLoggingEnabled()
        if (!recordHttpRequest && diagnostics == null && balance == null) {
            return chain.proceed(request)
        }

        val startedAt = java.time.Instant.now()
        val startTime = startedAt.toEpochMilli()
        val startNanos = System.nanoTime()
        val requestHeaders = if (recordHttpRequest) request.headers.toSafeMap() else emptyMap()
        val secrets = request.headers.names().filter { it.lowercase() !in SAFE_HEADER_FIELDS }.flatMap { name ->
            request.headers.values(name).flatMap { listOf(it, it.removePrefix("Bearer ").removePrefix("Basic ")) }
        } + request.url.queryParameterNames.mapNotNull { request.url.queryParameter(it) }
        val requestBody = if (recordHttpRequest) request.body.readDetailedBody(request.header("Content-Encoding"), secrets) else null

        val response: Response
        var error: String? = null

        try {
            response = chain.proceed(request)
        } catch (e: Exception) {
            error = sanitizeErrorMessage(e.message)
            val completedAt = System.currentTimeMillis()
            val durationNanos = (System.nanoTime() - startNanos).coerceAtLeast(0L)
            val durationMs = durationNanos / 1_000_000L
            buildUnifiedRequestLog(
                diagnostics = diagnostics,
                balance = balance,
                recordHttpRequest = recordHttpRequest,
                startedAt = startedAt,
                endpointOrigin = "${request.url.scheme}://${request.url.host}:${request.url.port}",
                durationPhase = "failed",
                url = request.url.toSafeLogUrl().takeIf { recordHttpRequest || balance != null },
                method = request.method.takeIf { recordHttpRequest || balance != null },
                requestHeaders = requestHeaders,
                requestBody = requestBody,
                durationMs = durationMs,
                error = error,
            )?.record()
            requestStatisticsRecorder?.record(
                diagnostics = diagnostics,
                timestamp = startTime,
                responseCode = null,
                durationMs = durationMs,
                totalDurationNanos = durationNanos,
                completedAt = completedAt,
            )
            throw e
        }

        val completedAt = System.currentTimeMillis()
        val durationNanos = (System.nanoTime() - startNanos).coerceAtLeast(0L)
        val durationMs = durationNanos / 1_000_000L
        if (!response.isSuccessful) {
            error = response.readSafeErrorReason()
        }
        val entry = buildUnifiedRequestLog(
            diagnostics = diagnostics,
            balance = balance,
            recordHttpRequest = recordHttpRequest,
            startedAt = startedAt,
            endpointOrigin = "${request.url.scheme}://${request.url.host}:${request.url.port}",
            durationPhase = "headers",
            url = request.url.toSafeLogUrl().takeIf { recordHttpRequest || balance != null },
            method = request.method.takeIf { recordHttpRequest || balance != null },
            requestHeaders = requestHeaders,
            requestBody = requestBody,
            responseCode = response.code,
            responseHeaders = if (recordHttpRequest) response.headers.toSafeMap() else emptyMap(),
            durationMs = durationMs,
            error = error,
        )
        entry?.record()
        requestStatisticsRecorder?.record(
            diagnostics = diagnostics,
            timestamp = startTime,
            responseCode = response.code,
            durationMs = durationMs,
            totalDurationNanos = durationNanos,
            completedAt = completedAt,
        )

        val type = response.body.contentType()?.toString().orEmpty().lowercase()
        val captured = if (recordHttpRequest && entry != null && (type.contains("json") || type.startsWith("text/") || type.contains("xml"))) {
            response.body.captureForLog(response.header("Content-Encoding")) { body ->
                Logging.updateResponseBody(entry.id, detailedLogBody(body, secrets))
            }
        } else response.body
        if (entry == null) return response
        return response.newBuilder().body(captured.observeLogCompletion { phase, failure ->
            Logging.updateRequestTiming(entry.id, (System.nanoTime() - startNanos).coerceAtLeast(0) / 1_000_000,
                phase, failure?.let { sanitizeErrorMessage(it) })
        }).build()
    }
}

private fun Response.readSafeErrorReason(): String {
    val responseBody = runCatching {
        val bytes = peekBody(LOG_BODY_LIMIT).bytes()
        decodeLogBytes(bytes, header("Content-Encoding"), body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
    }.getOrNull()
    return extractLoggedResponseError(responseBody)
        ?: "HTTP $code ${message.takeIf(String::isNotBlank).orEmpty()}".trim()
}

internal fun extractLoggedResponseError(body: String?): String? {
    val normalized = body?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val reason = extractErrorReason(normalized) ?: normalized.lineSequence()
        .map(String::trim)
        .firstOrNull(String::isNotEmpty)
        ?: return null
    return sanitizeErrorMessage(reason)
        ?.replace(Regex("[\\r\\n\\t]+"), " ")
        ?.replace(Regex(" {2,}"), " ")
        ?.take(MAX_LOGGED_ERROR_REASON_CHARS)
        ?.trim()
        ?.takeIf(String::isNotEmpty)
}

internal fun buildUnifiedRequestLog(
    diagnostics: ProviderRequestDiagnostics?,
    recordHttpRequest: Boolean,
    balance: BalanceLogContext? = null,
    url: String? = null,
    method: String? = null,
    requestHeaders: Map<String, String> = emptyMap(),
    requestBody: String? = null,
    responseCode: Int? = null,
    responseHeaders: Map<String, String> = emptyMap(),
    durationMs: Long? = null,
    error: String? = null,
    startedAt: java.time.Instant = java.time.Instant.now(),
    durationPhase: String? = null,
    endpointOrigin: String? = null,
): LogEntry? = when {
    diagnostics != null ->
            LogEntry.ProviderRequestLog(
                timestamp = startedAt.toEpochMilli(),
                preciseTimestamp = startedAt.toString(),
                durationPhase = durationPhase,
                provider = diagnostics.provider,
                model = diagnostics.model,
                channel = diagnostics.channel.name,
                operation = diagnostics.operation.name,
                endpointOrigin = endpointOrigin,
                parameters = diagnostics.parameters.mapValues { (key, value) ->
                    if (key.isSensitiveLogField()) REDACTED else detailedLogBody(value)
                } + actualRequestParameters(requestBody).takeIf { recordHttpRequest }.orEmpty() +
                    diagnostics.requestId?.let { mapOf("request_id" to it) }.orEmpty(),
                responseCode = responseCode,
                durationMs = durationMs,
                error = error,
                url = url.takeIf { recordHttpRequest },
                method = method.takeIf { recordHttpRequest },
                requestHeaders = requestHeaders.takeIf { recordHttpRequest }.orEmpty(),
                requestBody = requestBody.takeIf { recordHttpRequest },
                responseHeaders = responseHeaders.takeIf { recordHttpRequest }.orEmpty(),
            )

    recordHttpRequest || balance != null -> LogEntry.RequestLog(
        timestamp = startedAt.toEpochMilli(),
        preciseTimestamp = startedAt.toString(),
        durationPhase = durationPhase,
        tag = "HTTP",
        balance = balance,
        url = requireNotNull(url),
        method = requireNotNull(method),
        requestHeaders = requestHeaders.takeIf { recordHttpRequest }.orEmpty(),
        requestBody = requestBody.takeIf { recordHttpRequest },
        responseCode = responseCode,
        responseHeaders = responseHeaders.takeIf { recordHttpRequest }.orEmpty(),
        durationMs = durationMs,
        error = error,
    )

    else -> null
}

private fun LogEntry.record() {
    when (this) {
        is LogEntry.ProviderRequestLog -> Logging.logProviderRequest(this)
        is LogEntry.RequestLog -> Logging.logRequest(this)
        is LogEntry.ErrorLog,
        is LogEntry.TextLog -> Unit
    }
}

internal fun actualRequestParameters(body: String?): Map<String, String> {
    val parsed = body?.let { runCatching { JsonInstantPretty.parseToJsonElement(detailedLogBody(it)) as? JsonObject }.getOrNull() }
        ?: return emptyMap()
    return parsed.filterKeys { it !in setOf("messages", "contents", "input", "prompt", "instructions", "tools", "content") }
        .mapKeys { "body.${it.key}" }.mapValues { (_, value) ->
            if (value is JsonPrimitive && value.isString) value.content else value.toString()
        }
}

internal fun Headers.toSafeMap(): Map<String, String> = names().associateWith { name ->
    if (name.lowercase() in SAFE_HEADER_FIELDS) get(name).orEmpty() else REDACTED
}

internal fun HttpUrl.toSafeLogUrl(): String {
    return newBuilder().apply {
        username(""); password(""); fragment(null)
        queryParameterNames.forEach { name -> setQueryParameter(name, REDACTED) }
    }.build().toString()
}

private fun RequestBody?.readDetailedBody(encoding: String?, secrets: List<String>): String? {
    if (this == null) return null
    if (isOneShot() || isDuplex()) return "[request body omitted: streaming body]"
    val length = runCatching { contentLength() }.getOrDefault(-1L)
    if (length < 0L) return "[request body omitted: unknown length]"
    if (length > LOG_BODY_LIMIT) return "[request body omitted: $length bytes]"
    return runCatching {
        val buffer = Buffer()
        val bounded = object : ForwardingSink(buffer) {
            override fun write(source: Buffer, byteCount: Long) {
                require(buffer.size + byteCount <= LOG_BODY_LIMIT) { "Request log body limit exceeded" }
                super.write(source, byteCount)
            }
        }.buffer()
        writeTo(bounded)
        bounded.flush()
        detailedLogBody(decodeLogBytes(buffer.readByteArray(), encoding, contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8), secrets)
    }.getOrElse { "[request body omitted: unreadable]" }
}

internal fun sanitizeRequestBody(body: String): String {
    if (body.isBlank()) return body
    val parsed = runCatching { JsonInstantPretty.parseToJsonElement(body) }.getOrNull()
        ?: return "[request body omitted: ${body.length} characters]"
    return sanitizeJsonForLog(parsed).toString()
}

private fun sanitizeJsonForLog(element: JsonElement, fieldName: String? = null): JsonElement {
    if (fieldName?.isSensitiveLogField() == true) return JsonPrimitive(REDACTED)
    if (fieldName != null && fieldName.lowercase() in SCHEMA_FIELDS) {
        return JsonPrimitive("[SCHEMA omitted]")
    }
    if (fieldName != null && fieldName.lowercase() in TEXT_FIELDS && element is JsonPrimitive) {
        val length = element.contentOrNull?.length ?: 0
        return JsonPrimitive("[TEXT omitted: $length characters]")
    }
    if (fieldName != null && fieldName.lowercase() in BINARY_FIELDS && element is JsonPrimitive) {
        val length = element.contentOrNull?.length ?: 0
        return JsonPrimitive("[BINARY omitted: $length characters]")
    }
    if (fieldName != null && fieldName.lowercase() in SEQUENCE_FIELDS) {
        return when (element) {
            is JsonArray -> JsonPrimitive("[${element.size} sequences omitted]")
            else -> JsonPrimitive("[SEQUENCE omitted]")
        }
    }
    if (fieldName != null && fieldName.lowercase() in URI_FIELDS && element is JsonPrimitive) {
        return JsonPrimitive("[URI omitted]")
    }

    return when (element) {
        is JsonObject -> buildJsonObject {
            element.forEach { (key, value) -> put(key, sanitizeJsonForLog(value, key)) }
        }
        is JsonArray -> buildJsonArray {
            element.forEach { add(sanitizeJsonForLog(it, fieldName)) }
        }
        is JsonPrimitive -> if (
            element.isString && fieldName?.lowercase() !in SAFE_STRING_FIELDS
        ) {
            JsonPrimitive("[STRING omitted: ${element.contentOrNull?.length ?: 0} characters]")
        } else {
            element
        }
        JsonNull -> element
    }
}

private fun String.isSensitiveLogField(): Boolean = me.rerere.common.android.DiagnosticSanitizer.sensitive(this)

private fun sanitizeErrorMessage(message: String?): String? = message?.let {
    me.rerere.common.android.DiagnosticSanitizer.text(it, MAX_LOGGED_ERROR_REASON_CHARS)
}
private val TEXT_FIELDS = setOf("text", "prompt", "input", "instructions", "content")
private val BINARY_FIELDS = setOf("data", "base64", "bytes")
private val SEQUENCE_FIELDS = setOf("stopsequences", "stop_sequences")
private val SCHEMA_FIELDS = setOf("responsejsonschema", "response_json_schema", "schema")
private val URI_FIELDS = setOf(
    "fileuri",
    "file_uri",
    "url",
    "uri",
    "imageurl",
    "image_url",
    "audiourl",
    "audio_url",
    "videourl",
    "video_url",
)
private val SAFE_HEADER_FIELDS = setOf(
    "accept",
    "accept-encoding",
    "content-encoding",
    "content-length",
    "content-type",
    "date",
    "server",
    "user-agent",
    "x-request-id",
)
private val SAFE_STRING_FIELDS = setOf(
    "model",
    "role",
    "type",
    "mimetype",
    "mime_type",
    "responsemimetype",
    "response_mime_type",
    "thinkinglevel",
    "thinking_level",
    "threshold",
    "category",
    "mediaresolution",
    "media_resolution",
    "level",
    "aspectratio",
    "aspect_ratio",
    "imagesize",
    "image_size",
    "quality",
    "size",
    "background",
    "outputformat",
    "output_format",
    "reasoningeffort",
    "reasoning_effort",
)
