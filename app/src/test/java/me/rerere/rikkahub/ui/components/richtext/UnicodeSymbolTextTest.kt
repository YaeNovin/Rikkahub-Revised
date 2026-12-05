package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.ui.theme.SymbolFontFamilies
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import org.junit.Assert.*
import org.junit.Test

class UnicodeSymbolTextTest {
    private val fonts = SymbolFontFamilies(FontFamily.Serif, FontFamily.Monospace, FontFamily.Cursive)

    @Test fun fallbackKeepsOriginalTextSurrogatesAndAnnotations() {
        val original = buildAnnotatedString {
            append("中文 A 𝓐𝔄𝔸 ℬ ⇧ ♡")
            addStringAnnotation("URL", "https://example.test", 5, 7)
        }
        val result = original.withSymbolFontFallback(fonts)
        assertEquals(original.text, result.text)
        assertEquals(original.getStringAnnotations(0, original.length), result.getStringAnnotations(0, result.length))
        assertEquals(3, result.spanStyles.count { it.end - it.start == 2 })
        assertEquals(SymbolFontRole.MATH, symbolFontRole(0x1D4D0))
        assertNull(symbolFontRole('A'.code))
        assertNull(symbolFontRole(0x2139)) // information emoji must retain its presentation selector
        assertNull(symbolFontRole(0x2B50)) // system Emoji remains a system glyph when bundled style is off
    }

    @Test fun sourceCodeAndInlinePlaceholdersKeepTheirOwnFont() {
        val original = buildAnnotatedString {
            pushStringAnnotation(CHAT_LITERAL_TAG, "true"); append("𝓐𝔄"); pop()
            pushStringAnnotation("androidx.compose.foundation.text.inlineContent", "fixture"); append("ℬ"); pop()
        }
        assertTrue(original.withSymbolFontFallback(fonts).spanStyles.isEmpty())
    }

    @Test fun arrowsAndOperatorsUseThePinnedFontThatActuallyContainsThem() {
        val source = AnnotatedString("前文 → ← ↔ ⇒ ⇔ ↦ ⟶ ⟷ ± × ÷ ≤ ≥ ≠ ∞ ∑ ∫ √ ∈ ∅ ➜ 后文")
        val result = source.withSymbolFontFallback(fonts)
        assertEquals(source.text, result.text)
        for (cp in "→←⇒⇔↦⟶⟷≤≥≠∞∑∫√∈∅") assertEquals(cp.toString(), SymbolFontRole.MATH, symbolFontRole(cp.code))
        assertNull(symbolFontRole('↔'.code)) // Keep emoji-capable arrows with their selectors.
        assertEquals(SymbolFontRole.SYMBOLS, symbolFontRole('➜'.code))
        val arrow = source.text.indexOf('→')
        assertEquals(fonts.math, result.spanStyles.single { it.start == arrow }.item.fontFamily)
        assertNull(symbolFontRole('中'.code))
        assertNull(symbolFontRole(0x27A1)) // Emoji presentation stays under the Emoji setting.
    }

    @Test fun cssUsesOrderedKnownFontNamesAndDoesNotConfuseSansWithSerif() {
        assertEquals(FontFamily.SansSerif, parseFontFamily("sans-serif"))
        assertEquals(FontFamily.SansSerif, parseFontFamily("'unknown', Arial, serif"))
        assertEquals(FontFamily.Cursive, parseFontFamily("'Caveat', cursive"))
        assertNull(parseFontFamily("my-serifish-font"))
        assertEquals("RikkaCaveat,system-ui,RikkaEmoji,sans-serif", ChatFontFamily.HANDWRITING.toProseCssFont())
    }

    @Test fun combiningMarksStayWithTheirBaseAndJoinerOrVariationSequencesAreNotSplit() {
        val source = AnnotatedString("𝓐\u0301 𝓐\u200d𝔄 𝓐\uDB40\uDD00 →\uFE0E ᚷ\u200dᚨ 𛀆\u3099")
        val result = source.withSymbolFontFallback(fonts)
        assertEquals(source.text, result.text)
        assertEquals(listOf(0 to 3), result.spanStyles.map { it.start to it.end })
    }
}
