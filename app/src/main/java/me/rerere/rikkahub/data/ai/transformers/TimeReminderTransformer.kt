package me.rerere.rikkahub.data.ai.transformers

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.toJavaInstant

private const val TIME_GAP_THRESHOLD_SECONDS = 3600L // 1 小时
private const val TIME_REMINDER_METADATA = "rikka_time_reminder"

/**
 * 时间提醒注入转换器
 *
 * Annotate the original user message, preserving its identity, timestamp and turn boundary.
 * These request-only parts never become additional user turns or persist in the conversation.
 */
object TimeReminderTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        if (!ctx.assistant.enableTimeReminder) return messages
        return applyTimeReminder(messages)
    }
}

internal fun applyTimeReminder(
    messages: List<UIMessage>,
    timeZone: TimeZone? = null,
): List<UIMessage> {
    var previousMessageTime: Instant? = null
    var previousLocalTime: LocalDateTime? = null
    var previousZoneKnown = false
    var firstUserFound = false
    return messages.map { current ->
        if (current.isSynthetic) return@map current
        // Recognize only app-owned parts. Literal <time_reminder> text remains user content.
        val originalParts = current.parts.filterNot {
            (it.metadata?.get(TIME_REMINDER_METADATA) as? JsonPrimitive)?.booleanOrNull == true
        }
        var updated = if (originalParts == current.parts) current else current.copy(parts = originalParts)
        val recordedZone = current.timestampZoneId?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: timeZone
        val zone = recordedZone ?: TimeZone.UTC
        if (current.role == MessageRole.USER) {
            val sentAt = current.createdAt.toInstant(zone)
            val gapSeconds = if (recordedZone != null && previousZoneKnown) previousMessageTime?.let { (sentAt - it).inWholeSeconds }
                else previousLocalTime?.let { (current.createdAt.toInstant(TimeZone.UTC) - it.toInstant(TimeZone.UTC)).inWholeSeconds }
            if (!firstUserFound || (gapSeconds != null && gapSeconds > TIME_GAP_THRESHOLD_SECONDS)) {
                updated = updated.copy(parts = listOf(buildTimeReminderPart(
                    if (firstUserFound) gapSeconds else null, sentAt, recordedZone,
                )) + originalParts)
            }
            firstUserFound = true
        }
        if (current.role == MessageRole.USER || current.role == MessageRole.ASSISTANT) {
            val startedAt = current.createdAt.toInstant(zone)
            val completionTime = current.finishedAt?.coerceAtLeast(current.createdAt) ?: current.createdAt
            previousLocalTime = completionTime
            previousMessageTime = completionTime.toInstant(zone).coerceAtLeast(startedAt)
            previousZoneKnown = recordedZone != null
        }
        updated
    }
}

private fun buildTimeReminderPart(gapSeconds: Long?, instant: Instant, timeZone: TimeZone?): UIMessagePart.Text {
    // Use one explicit zone and locale-independent ISO representation for a stable request prefix.
    val sentAt = instant.toJavaInstant().atZone(ZoneId.of(timeZone?.id ?: "UTC"))
    val timeStr = if (timeZone != null) sentAt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        else sentAt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
    val zoneLabel = timeZone?.id ?: "local time; original timezone not recorded"
    val content = if (gapSeconds != null) {
        val gapText = formatGap(gapSeconds)
        "<time_reminder>Message sent at: $timeStr [$zoneLabel], ${sentAt.dayOfWeek} ($gapText since previous conversation message)</time_reminder>"
    } else {
        "<time_reminder>Message sent at: $timeStr [$zoneLabel], ${sentAt.dayOfWeek}</time_reminder>"
    }
    return UIMessagePart.Text(content, metadata = buildJsonObject { put(TIME_REMINDER_METADATA, true) })
}

private fun formatGap(seconds: Long): String {
    return when {
        seconds < 3600 -> "${seconds / 60} min"
        seconds < 86400 -> "${seconds / 3600} h"
        else -> "${seconds / 86400} d"
    }
}
