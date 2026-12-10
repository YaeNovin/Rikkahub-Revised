package me.rerere.rikkahub.data.ai.transformers

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class TimeReminderTransformerTest {
    @Test fun `application generated user injections neither receive a reminder nor change real turn timing`() {
        val first = user("first", 10)
        val injection = user("generated capability instruction", 20).copy(isSynthetic = true)
        val next = user("next", 10, minute = 30)
        val result = applyTimeReminder(listOf(injection, first, injection, next), zone)
        assertEquals(injection, result[0])
        assertEquals(injection, result[2])
        assertEquals(1, reminders(result).size)
        assertEquals(next, result.last())
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val zone = TimeZone.of("Asia/Shanghai")
    private fun user(text: String, hour: Int, day: Int = 22, minute: Int = 0) = UIMessage(
        role = MessageRole.USER, parts = listOf(UIMessagePart.Text(text)),
        createdAt = LocalDateTime(2026, 2, day, hour, minute),
    )
    private fun reminders(messages: List<UIMessage>) = messages.flatMap { it.parts }
        .filterIsInstance<UIMessagePart.Text>().filter { it.text.startsWith("<time_reminder>") }

    @Test fun `first user retains identity time attachments and a single conversation turn`() {
        val original = user("Hello", 10).copy(parts = listOf(UIMessagePart.Text("Hello"),
            UIMessagePart.Image("file:///test.png"), UIMessagePart.Audio("file:///test.mp3")))
        val result = applyTimeReminder(listOf(original), zone).single()
        assertEquals(original.id, result.id)
        assertEquals(original.createdAt, result.createdAt)
        assertEquals(original.role, result.role)
        assertEquals(original.parts, result.parts.drop(1))
        val text = reminders(listOf(result)).single().text
        assertTrue(text.contains("Message sent at: 2026-02-22T10:00:00+08:00 [Asia/Shanghai]"))
        assertTrue(text.contains("SUNDAY"))
        assertFalse(text.contains("Current time"))
        assertFalse(text.contains("since previous"))
    }

    @Test fun `threshold remains strictly greater than one hour`() {
        for (next in listOf(user("soon", 10, minute = 30), user("exact", 11))) {
            val result = applyTimeReminder(listOf(user("first", 10), next), zone)
            assertEquals(2, result.size)
            assertEquals(1, reminders(result).size)
            assertEquals(next, result.last())
        }
        val result = applyTimeReminder(listOf(user("first", 10), user("later", 11, minute = 1)), zone)
        assertEquals(2, reminders(result).size)
        assertTrue(reminders(result).last().text.contains("1 h since previous conversation message"))
    }

    @Test fun `historical gaps keep original timestamps and do not add user messages`() {
        val original = listOf(user("first", 10, day = 20), user("second", 10, day = 21), user("third", 10))
        val result = applyTimeReminder(original, zone)
        assertEquals(original.map { it.id }, result.map { it.id })
        assertEquals(original.map { it.createdAt }, result.map { it.createdAt })
        assertEquals(3, reminders(result).size)
        assertTrue(reminders(result)[1].text.contains("1 d since previous conversation message"))
        assertTrue(reminders(result)[2].text.contains("2026-02-22T10:00:00+08:00"))
    }

    @Test fun `long running answer uses completion time and ignores synthetic system and tool timestamps`() {
        val first = user("start", 8)
        val answer = UIMessage.assistant("answer").copy(createdAt = LocalDateTime(2026, 2, 22, 8, 1),
            finishedAt = LocalDateTime(2026, 2, 22, 10, 0))
        val system = UIMessage.system("injection").copy(createdAt = LocalDateTime(2030, 1, 1, 0, 0))
        val tool = UIMessage(role = MessageRole.TOOL, parts = listOf(UIMessagePart.Text("result")))
        val soon = user("soon", 10, minute = 30)
        val result = applyTimeReminder(listOf(first, answer, system, tool, soon), zone)
        assertEquals(1, reminders(result).size)
        assertEquals(soon, result.last())
        val later = applyTimeReminder(listOf(first, answer, system, tool, user("late", 12)), zone)
        assertTrue(reminders(later).last().text.contains("2 h since previous conversation message"))
        assertEquals(listOf(answer, system, tool), later.subList(1, 4))
    }

    @Test fun `negative gaps and invalid completion order do not fabricate elapsed time`() {
        val first = user("first", 10)
        val answer = UIMessage.assistant("answer").copy(createdAt = LocalDateTime(2026, 2, 22, 12, 0),
            finishedAt = LocalDateTime(2026, 2, 22, 9, 0))
        val result = applyTimeReminder(listOf(first, answer, user("clock changed", 11)), zone)
        assertEquals(1, reminders(result).size)
    }

    @Test fun `repeat application and serialization are stable and original history is untouched`() {
        val original = listOf(user("first", 10), user("later", 12))
        val before = json.encodeToString(original)
        val first = applyTimeReminder(original, zone)
        assertEquals(first, applyTimeReminder(original, zone))
        assertEquals(first, applyTimeReminder(first, zone))
        assertEquals(first, applyTimeReminder(json.decodeFromString<List<UIMessage>>(json.encodeToString(first)), zone))
        assertEquals(before, json.encodeToString(original))
    }

    @Test fun `literal reminder tags are not mistaken for app generated metadata`() {
        val original = user("<time_reminder>my quotation</time_reminder>", 10)
        val result = applyTimeReminder(listOf(original), zone).single()
        assertEquals(original.parts, result.parts.drop(1))
        assertEquals(result, applyTimeReminder(listOf(result), zone).single())
    }

    @Test fun `timestamps use the selected zone including fractional UTC offsets and ignore locale changes`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.JAPAN)
            val first = applyTimeReminder(listOf(user("hello", 10)), TimeZone.of("Asia/Kathmandu"))
            Locale.setDefault(Locale.GERMANY)
            assertEquals(first, applyTimeReminder(listOf(first.single()), TimeZone.of("Asia/Kathmandu")))
            assertTrue(reminders(first).single().text.contains("10:00:00+05:45 [Asia/Kathmandu]"))
        } finally { Locale.setDefault(previous) }
    }

    @Test fun `non user and empty histories remain unchanged`() {
        assertTrue(applyTimeReminder(emptyList(), zone).isEmpty())
        val original = listOf(UIMessage.system("system"), UIMessage.assistant("answer"))
        assertEquals(original, applyTimeReminder(original, zone))
    }

    @Test fun `recorded zones survive device zone locale changes retries and appended turns`() {
        val first = user("first", 10).copy(timestampZoneId = "Asia/Shanghai")
        val initial = applyTimeReminder(listOf(first))
        val before = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
            assertEquals(initial, applyTimeReminder(listOf(first)))
            assertEquals(initial, applyTimeReminder(initial))
            val next = user("later", 12).copy(timestampZoneId = "Asia/Shanghai")
            assertEquals(initial.single(), applyTimeReminder(listOf(first, next)).first())
            assertEquals(initial, applyTimeReminder(json.decodeFromString<List<UIMessage>>(json.encodeToString(listOf(first)))))
        } finally { java.util.TimeZone.setDefault(before) }
    }

    @Test fun `legacy messages never gain an invented device offset`() {
        val legacy = user("legacy", 10)
        val initial = applyTimeReminder(listOf(legacy))
        val before = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kathmandu"))
            assertEquals(initial, applyTimeReminder(listOf(legacy)))
            assertTrue(initial.single().toText().contains("original timezone not recorded"))
            assertFalse(initial.single().toText().contains("+05:45"))
        } finally { java.util.TimeZone.setDefault(before) }
    }
}
