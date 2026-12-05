package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.data.render.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class JapaneseFontPlanTest {
    @Test fun `selected Japanese fonts are bundled as genuine Regular faces`() {
        for (font in listOf(LocalFontStyle.KLEE_ONE, LocalFontStyle.HINA_MINCHO)) {
            assertEquals("1.100", font.version); assertEquals(400, font.weightMin); assertEquals(400, font.weightMax)
            assertTrue(font.bundled); assertTrue(File("src/main/assets/${font.asset}").isFile)
            assertEquals(font, LocalFontStyles.resolve(font.id))
        }
    }

    @Test fun `native kana glyph substitution retains original alternate text links and UTF16 offsets`() {
        val original = buildAnnotatedString {
            append("𠮷 ")
            pushLink(LinkAnnotation.Url("https://example.test/kana"))
            pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, "ja")
            pushStringAnnotation(LOCAL_FONT_TAG, "klee-one")
            append("か\u3099 は\u309a ヽ\u3099"); pop(); pop(); pop(); append(" 後")
        }.withLocalFontStyles(mapOf(LocalFontStyle.KLEE_ONE to FontFamily.Serif))
        val glyphs = japaneseKanaGlyphs(original)
        assertEquals(listOf("が", "ぱ", "ヾ"), glyphs.map { it.display })
        val result = original.withJapaneseKanaAnnotations(glyphs)
        assertEquals(original.text, result.text)
        assertEquals(original.getLinkAnnotations(0, original.length), result.getLinkAnnotations(0, result.length))
        for (glyph in glyphs) assertEquals(2, glyph.end - glyph.start)
    }

    @Test fun `kana repair stays outside code unavailable fonts and noncanonical clusters`() {
        fun source(id: String, value: String, literal: Boolean = false) = buildAnnotatedString {
            pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, "ja")
            pushStringAnnotation(LOCAL_FONT_TAG, id)
            if (literal) pushStringAnnotation(CHAT_LITERAL_TAG, "code")
            append(value)
            if (literal) pop()
            pop(); pop()
        }
        val families = listOf(LocalFontStyle.KLEE_ONE, LocalFontStyle.HINA_MINCHO).associateWith { FontFamily.Serif }
        for (s in listOf(source("hina-mincho", "か\u3099"), source("klee-one", "あ\u3099"),
            source("klee-one", "か\u3099\uFE00"), source("klee-one", "か\u3099", true))) {
            assertTrue(japaneseKanaGlyphs(s.withLocalFontStyles(families)).isEmpty())
        }
    }
}
