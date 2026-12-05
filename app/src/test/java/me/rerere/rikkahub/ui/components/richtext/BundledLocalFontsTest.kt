package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.data.render.*
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BundledLocalFontsTest {
    private val cases = listOf(
        Triple("caveat", "", "Handwritten Café"),
        Triple("lxgw-wenkai-gb", "zh-Hans", "春风又绿江南岸。"),
        Triple("lxgw-wenkai-tc", "zh-Hant", "春風又綠江南岸。"),
        Triple("klee-one", "ja", "春の風。が が ぱ ぱ。"),
        Triple("hina-mincho", "ja", "花の色。「文学」ゝゞヽ。"),
    )

    @Test fun `plain text language and no-object contract matches native markup without changing source`() {
        for ((id, language, text) in cases) {
            val font = LocalFontStyles.resolve(id)!!
            assertTrue(LocalFontContentPolicy.accepts(font, text, language))
            val native = buildAnnotatedString {
                pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, language)
                pushStringAnnotation(LOCAL_FONT_TAG, id); append(text); pop(); pop()
            }.withLocalFontStyles(mapOf(font to FontFamily.Serif))
            assertEquals(text, native.text)
            assertEquals(1, native.spanStyles.size)
            val markup = "<span data-font=\"$id\"" + (if (language.isEmpty()) "" else " lang=\"$language\"") + ">$text</span>"
            assertTrue(runCatching { me.rerere.rikkahub.data.ai.tools.parseRenderRequest(buildJsonObject {
                put("renderer", "inline_font"); put("source", markup)
            }) }.isSuccess)
            for (forbidden in listOf(" 🫫", " →", " ∑", " 𝓐", " ${'$'}x^2${'$'}", " \\ce{H2O}", " 1️⃣")) {
                assertFalse("$id $forbidden", LocalFontContentPolicy.accepts(font, text + forbidden, language))
            }
        }
        assertFalse(LocalFontContentPolicy.accepts(LocalFontStyle.WENKAI_GB, "日本語です", "zh-Hans"))
        assertFalse(LocalFontContentPolicy.accepts(LocalFontStyle.WENKAI_TC, "English", "zh-Hant"))
        assertFalse(LocalFontContentPolicy.accepts(LocalFontStyle.KLEE_ONE, "中文", "zh"))
        assertFalse(LocalFontContentPolicy.accepts(LocalFontStyle.HINA_MINCHO, "中文", null))
        assertFalse(LocalFontContentPolicy.accepts(LocalFontStyle.KLEE_ONE, "中文 ABC", "ja"))
        assertFalse(LocalFontContentPolicy.accepts(LocalFontStyle.KLEE_ONE, "漢字", "ja-"))
    }

    @Test fun `invalid mixed font directives keep Markdown objects links original text and language isolation`() {
        for (source in listOf(
            "<span data-font='klee-one' lang='ja'>日本語 🫫</span>",
            "<span data-font='caveat'>**bold**</span>",
            "<span data-font='caveat'>[link](https://example.test)</span>",
            "<span data-font='caveat'>`code`</span>",
            "<span data-font='caveat'>A <ruby>漢<rt>かん</rt></ruby></span>",
            "<span data-font='lxgw-wenkai-gb' lang='ja'>漢字</span>",
            "<span data-font='klee-one' lang='ja'>漢字 English</span>",
            "<span data-font='klee-one'>漢字</span>",
            "<span data-font='caveat'>a <span data-font='caveat'>b</span></span>",
        )) {
            val doc = Jsoup.parseBodyFragment(academicProseHtml(buildMarkdownDocument(source).body().childNodes(), LinguisticRenderingSettings(), true))
            assertTrue(source + doc.html(), doc.select("[data-font]").isEmpty())
            assertTrue(doc.text().isNotBlank())
            assertTrue(source, runCatching { me.rerere.rikkahub.data.ai.tools.parseRenderRequest(buildJsonObject {
                put("renderer", "inline_font"); put("source", source)
            }) }.isFailure)
        }
    }

    @Test fun produceBundledFontAndPolicyFixtures() {
        val dir = File("build/reports/bundled-fonts").apply { mkdirs() }
        val source = cases.joinToString("\n\n") { (id, lang, text) ->
            "<span data-font=\"$id\"" + (if (lang.isEmpty()) "" else " lang=\"$lang\"") + ">$text</span>"
        } + """

            <span data-font="klee-one" lang="zh-Hans">错误语言</span> <span data-font="lxgw-wenkai-gb" lang="zh-Hans">中文かな</span>

            <span data-font="caveat">Mixed 🫫 →</span> <span data-font="caveat">**Mixed bold**</span> <span data-font="klee-one">未声明</span>

            <span data-font="caveat">Mixed ${'$'}\sum_{i=1}^{n}i${'$'}</span>；${'$'}\ce{H2O}${'$'}；<ruby>漢字<rt>かんじ</rt></ruby>；/t͡ʃ/。

            <vertical lang="ja"><span data-font="klee-one" lang="ja">「春の風。」が が。〱〲〳〴〵。</span><ruby>古文<rt>こぶん</rt></ruby><tcy>12</tcy>年。</vertical>

            | 類型 | 内容 |
            | --- | --- |
            | 中文 | <span data-font="lxgw-wenkai-gb" lang="zh-Hans">中文表格</span> |

            > <span data-font="hina-mincho" lang="ja">日本語の引用。</span>

            [<span data-font="klee-one" lang="ja">リンク</span>](https://example.test/link)

            ```html
            <span data-font="klee-one" lang="ja">literal source</span>
            ```
        """.trimIndent()
        for (dark in listOf(false, true)) {
            val colors = if (dark) darkColorScheme() else lightColorScheme()
            val name = if (dark) "dark" else "light"
            dir.resolve("$name.html").writeText(buildAcademicProsePage(buildMarkdownDocument(source).body().children()
                .filter { it.normalName() == "p" || it.hasAttr(ACADEMIC_SOURCE) }, LinguisticRenderingSettings(), true, colors))
            dir.resolve("preview-$name.html").writeText(buildMarkdownPreviewHtml(File("src/main/assets/html/mark.html").readText(), source, colors))
        }
        val matrix = buildJsonArray {
            for ((id, lang, text) in cases) for (suffix in listOf("", " 🫫", " →", " ${'$'}x^2${'$'}", " \\frac{1}{2}", " 1️⃣")) {
                add(buildJsonObject { put("id", id); put("language", lang); put("text", text + suffix)
                    put("allowed", LocalFontContentPolicy.accepts(LocalFontStyles.resolve(id)!!, text + suffix, lang)) })
            }
        }
        dir.resolve("policy-cases.json").writeText(matrix.toString())
    }
}
