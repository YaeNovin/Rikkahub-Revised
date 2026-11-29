package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.*
import org.junit.Test

class EmojiGlyphFallbackTest {
    @Test fun systemModeAddsFontsOnlyToMissingWholeSequencesIncludingCode() {
        val text = buildAnnotatedString {
            append("😀 🫫 👩🏽‍💻")
            addStringAnnotation("URL", "https://example.test", 3, 5)
            addStringAnnotation("rikkahub.literal", "true", 6, length)
        }
        val ranges = listOf(EmojiGlyphRange(0, 2), EmojiGlyphRange(3, 5), EmojiGlyphRange(6, text.length))
        val checked = mutableListOf<String>()
        val result = text.withMissingEmojiFonts(ranges, FontFamily.Serif) { sequence ->
            checked += sequence
            sequence == "😀"
        }
        assertEquals(listOf("😀", "🫫", "👩🏽‍💻"), checked)
        assertEquals(text.text, result.text)
        assertEquals(text.getStringAnnotations(0, text.length), result.getStringAnnotations(0, result.length))
        assertEquals(listOf(3 to 5, 6 to text.length), result.spanStyles.map { it.start to it.end })
        assertTrue(result.spanStyles.all { it.item.fontFamily == FontFamily.Serif })
    }

    @Test fun placeholdersStayUnderTheirOwnRendererAndInvalidRangesDoNotCrash() {
        val text = buildAnnotatedString {
            pushStringAnnotation("androidx.compose.foundation.text.inlineContent", "fixture")
            append("🫫"); pop()
        }
        val result = text.withMissingEmojiFonts(listOf(EmojiGlyphRange(0, 2), EmojiGlyphRange(-1, 2), EmojiGlyphRange(2, 9)),
            FontFamily.Serif) { error("Placeholder must not be checked as text") }
        assertTrue(result.spanStyles.isEmpty())
        assertEquals(text.text, result.text)
    }
}
