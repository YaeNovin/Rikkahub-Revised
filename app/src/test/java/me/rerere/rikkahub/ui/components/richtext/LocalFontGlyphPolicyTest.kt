package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.*
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.render.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LocalFontGlyphPolicyTest {
    private val fonts = LocalFontStyle.entries.filter { it.languageScope != "unrestricted" }
    private val han = "骨直令返辺辻葛祇漢字。"

    @Test fun `physical face pins region weight and shaping independent of supplied language aliases`() {
        for (font in fonts) for (lang in when (font.shapingLocale) {
            "zh-Hans" -> listOf("zh", "zh-CN", "zh-SG", "zh-Hans", "zh-Hans-CN")
            "zh-Hant" -> listOf("zh", "zh-TW", "zh-HK", "zh-MO", "zh-Hant", "zh-Hant-TW")
            else -> listOf("ja", "ja-JP", "ja-Jpan", "ja-Jpan-JP")
        }) {
            assertTrue("${font.id} $lang", LocalFontContentPolicy.accepts(font, han, lang))
            val native = buildAnnotatedString {
                pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, lang)
                pushStringAnnotation(LOCAL_FONT_TAG, font.id); append(han); pop(); pop()
            }.withLocalFontStyles(mapOf(font to FontFamily.Serif))
            val style = native.spanStyles.single().item
            assertEquals(font.shapingLocale, style.localeList!!.single().toLanguageTag())
            assertEquals(FontWeight.Normal, style.fontWeight)
            assertEquals(FontStyle.Normal, style.fontStyle)
            assertEquals(FontSynthesis.None, style.fontSynthesis)
            assertEquals("'locl' 1", style.fontFeatureSettings)
            val source = "<span data-font='${font.id}' lang='$lang'>$han</span>"
            val html = Jsoup.parseBodyFragment(academicProseHtml(buildMarkdownDocument(source).body().childNodes(), LinguisticRenderingSettings(), true))
            assertEquals(font.shapingLocale, html.selectFirst("[data-font]")!!.attr("lang"))
            assertEquals(han, html.text())
        }
    }

    @Test fun `regional conflicts and unsupported glyphs cancel whole span without source conversion`() {
        val cases = listOf(
            Triple(LocalFontStyle.WENKAI_GB, "zh-Hant", han),
            Triple(LocalFontStyle.WENKAI_GB, "zh-TW", han),
            Triple(LocalFontStyle.WENKAI_GB, "zh-Hans-HK", han),
            Triple(LocalFontStyle.WENKAI_TC, "zh-Hans", han),
            Triple(LocalFontStyle.WENKAI_TC, "zh-CN", han),
            Triple(LocalFontStyle.WENKAI_TC, "zh-Hant-SG", han),
            Triple(LocalFontStyle.WENKAI_GB, "zh-Latn", han),
            Triple(LocalFontStyle.KLEE_ONE, "ja-Latn", han),
            Triple(LocalFontStyle.WENKAI_GB, "zh-Hans", "中文𠀀"),
            Triple(LocalFontStyle.WENKAI_TC, "zh-Hant", "中文𠀀"),
            Triple(LocalFontStyle.KLEE_ONE, "ja", "文字〱"),
            Triple(LocalFontStyle.HINA_MINCHO, "ja", "文字𠮷"),
            Triple(LocalFontStyle.HINA_MINCHO, "ja", "文字　文章"),
            Triple(LocalFontStyle.HINA_MINCHO, "ja", "文字ヾ"),
            Triple(LocalFontStyle.KLEE_ONE, "ja", "辻\uDB40\uDD00"),
            Triple(LocalFontStyle.HINA_MINCHO, "ja", "辻\uDB40\uDD00"),
            Triple(LocalFontStyle.KLEE_ONE, "ja", "あ\u3099"),
        )
        for ((font, lang, text) in cases) {
            assertFalse("${font.id} $lang $text", LocalFontContentPolicy.accepts(font, text, lang))
            val native = buildAnnotatedString {
                pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, lang)
                pushStringAnnotation(LOCAL_FONT_TAG, font.id); append(text); pop(); pop()
            }.withLocalFontStyles(mapOf(font to FontFamily.Serif))
            assertTrue(native.spanStyles.isEmpty()); assertEquals(text, native.text)
            val source = "<span data-font='${font.id}' lang='$lang'>$text</span>"
            val html = Jsoup.parseBodyFragment(academicProseHtml(buildMarkdownDocument(source).body().childNodes(), LinguisticRenderingSettings(), true))
            assertTrue(source, html.select("[data-font]").isEmpty())
            assertEquals(text, html.body().wholeText())
        }
    }

    @Test fun `canonical kana and genuinely covered variations retain exact source sequences`() {
        assertTrue(LocalFontContentPolicy.accepts(LocalFontStyle.KLEE_ONE, "か\u3099 は\u309a ヽ\u3099", "ja"))
        assertTrue(LocalFontGlyphPolicy.covers(LocalFontStyle.HINA_MINCHO, "か\u3099"))
        for (font in fonts) {
            assertFalse(font.id, LocalFontGlyphPolicy.covers(font, "骨\uDB40\uDDEF"))
            assertFalse(font.id, LocalFontGlyphPolicy.covers(font, "𠀀"))
        }
        // The stricter CJK rule does not change Caveat/global foreign fonts.
        assertTrue(LocalFontContentPolicy.accepts(LocalFontStyle.CAVEAT, "原有字体 Café", null))
    }

    @Test fun produceRegionalGlyphFixtures() {
        val dir = File("build/reports/bundled-fonts").apply { mkdirs() }
        val cases = buildJsonArray {
            for (font in fonts) for (language in listOf("zh", "zh-Hans", "zh-Hant", "zh-CN", "zh-TW", "zh-Hans-HK", "ja", "ja-Jpan-JP", "ja-Latn", ""))
                for (text in listOf(han, "漢字𠀀", "漢字𠮷", "漢字〱", "漢字　", "漢字ヾ", "か\u3099", "あ\u3099", "辻\uDB40\uDD00")) {
                    add(buildJsonObject { put("id", font.id); put("language", language); put("text", text)
                        put("allowed", LocalFontContentPolicy.accepts(font, text, language)) })
                }
        }
        dir.resolve("glyph-policy-cases.json").writeText(cases.toString())
        val source = fonts.joinToString("\n\n") { font ->
            "<span data-font='${font.id}' lang='${font.shapingLocale}'>$han</span>"
        }
        val colors = lightColorScheme()
        val output = File("build/reports/local-font-glyphs").apply { mkdirs() }
        output.resolve("academic.html").writeText(buildAcademicProsePage(buildMarkdownDocument(source).body().childNodes(), LinguisticRenderingSettings(), true, colors))
        output.resolve("preview.html").writeText(buildMarkdownPreviewHtml(File("src/main/assets/html/mark.html").readText(), source, colors))
    }
}
