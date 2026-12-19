package me.rerere.rikkahub.data.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionalFontPolicyTest {
    private val preferences = RegionalFontPreferences(
        simplifiedChinese = LocalFontStyle.WENKAI_GB.id,
        traditionalChinese = LocalFontStyle.WENKAI_TC.id,
        japanese = LocalFontStyle.KLEE_ONE.id,
    )

    @Test fun `default regional preferences keep all scripts on the system font`() {
        val defaults = RegionalFontPreferences()
        assertTrue(regionalFontRanges("简体中文。繁體中文。日本語。", "zh-Hans-CN", defaults).isEmpty())
        assertTrue(regionalFontRanges("簡単な日本語。", "ja-JP", defaults).isEmpty())
    }

    @Test fun `application locale selects Han face and kana identifies Japanese sentences`() {
        val text = "繁體漢字。日本語の文章。"
        val ranges = regionalFontRanges(text, "zh-Hant-TW", preferences)
        assertEquals(listOf(LocalFontStyle.WENKAI_TC.id, LocalFontStyle.KLEE_ONE.id), ranges.map { it.fontId })
        assertEquals(listOf("繁體漢字。", "日本語の文章。"), ranges.map { text.substring(it.start, it.end) })
    }

    @Test fun `simplified and Japanese app locales disambiguate Han-only text`() {
        assertEquals(LocalFontStyle.WENKAI_GB.id,
            regionalFontRanges("汉字", "zh-CN", preferences).single().fontId)
        assertEquals(LocalFontStyle.KLEE_ONE.id,
            regionalFontRanges("漢字", "ja-JP", preferences).single().fontId)
    }

    @Test fun `explicit language overrides app locale and disabled choice falls back`() {
        assertEquals(LocalFontStyle.WENKAI_TC.id,
            regionalFontRanges("漢字", "zh-Hans-CN", preferences, "zh-Hant").single().fontId)
        val disabled = preferences.copy(japanese = "")
        assertTrue(regionalFontRanges("漢字", "zh-Hans-CN", disabled, "ja").isEmpty())
        assertTrue(regionalFontRanges("English only", "zh-Hans-CN", preferences).isEmpty())
        assertTrue(regionalFontRanges("日本語", "zh-Hans-CN", preferences, "en").isEmpty())
    }
}
