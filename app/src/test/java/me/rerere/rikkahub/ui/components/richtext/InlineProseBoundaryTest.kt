package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class InlineProseBoundaryTest {
    private fun markup(source: String, enabled: Boolean = true): String = academicProseHtml(
        buildMarkdownDocument(source).body().childNodes(),
        LinguisticRenderingSettings(ipa = enabled, ruby = enabled, literary = enabled), enabled,
    )

    @Test fun rubyAndIpaParagraphsUseNativeTextRegardlessOfParagraphCount() {
        repeat(32) { index ->
            val body = nativeAcademicMarkup(markup("正文$index <ruby>漢<rt>かん</rt></ruby>，/t͡ʃ/，${'$'}x_i^2${'$'} 后文"))!!
            assertEquals("かん", body.selectFirst("ruby rt")!!.text())
            assertEquals("x_i^2", body.selectFirst(".prose-math")!!.text())
            assertTrue(body.text().startsWith("正文$index")); assertTrue(body.text().endsWith("后文"))
        }
    }

    @Test fun shortGfmDocumentsRemainAvailableAcrossMoreThanSixOrTwentyFourMessages() {
        val sources = (0..31).map { "cache-boundary-$it **正文** <ruby>漢<rt>かん</rt></ruby> /t͡ʃ/" }
        sources.forEach { preloadMarkdownDocument(it) }
        sources.forEach { assertTrue(it, isMarkdownDocumentCached(it)) }
    }

    @Test fun slashPairsNeverConsumeProsePathsOrMarkdown() {
        listOf("/中文和ɐ混排/", "/ɐ **bold**/", "/API 参数 ə/", "/folder/ɐ/file", "https://example.org/ɐ/", "\\/ɐ/").forEach {
            assertEquals(it, decorateInlineIpa(it))
        }
        val body = Jsoup.parseBodyFragment(markup("正文 /t͡ʃ/ 后文 /ˈkæt/ 结束"))
        assertEquals(listOf("/t͡ʃ/", "/ˈkæt/"), body.select(".ipa").map { it.text() })
        assertEquals("正文 /t͡ʃ/ 后文 /ˈkæt/ 结束", body.text())
    }

    @Test fun macroAtStartDoesNotTurnRestOfLineIntoMath() {
        listOf("\\sum of the results", "\\sqrt{unfinished").forEach {
            assertEquals(it, normalizeMarkdownLatex(it))
            assertTrue(buildMarkdownDocument(it).select("[$ACADEMIC_SOURCE]").none { marker -> academicSource(marker)?.contains("class=\"math\"") == true })
        }
        listOf("\\frac{a}{b}" to " 后面是正文 /t͡ʃ/", "\\mathbf{A}" to " is a label").forEach { (macro, prose) ->
            val body = Jsoup.parseBodyFragment(markup(macro + prose))
            assertEquals(listOf(macro), body.select(".prose-math").map { it.wholeText() })
            assertTrue(body.text().contains(prose.trim()))
        }
        assertEquals("$$\\frac{a}{b}$$", normalizeMarkdownLatex("\\frac{a}{b}"))
        val body = Jsoup.parseBodyFragment(markup("前${'$'}x+y${'$'}中${'$'}a/b${'$'}后"))
        assertEquals(listOf("x+y", "a/b"), body.select(".prose-math").map { it.text() })
        assertEquals("前x+y中a/b后", body.text())
    }

    @Test fun unmatchedInlineDelimitersDoNotConsumeLaterParagraphs() {
        val source = "前文 \\(x\n\n这是另一个段落，包含 /t͡ʃ/ 和普通正文\n\n最后才出现 \\)"
        val body = Jsoup.parseBodyFragment(markup(source))
        assertTrue(body.select(".prose-math").isEmpty())
        assertTrue(body.text().contains("这是另一个段落"))
        assertEquals(1, body.select(".ipa").size)
    }

    @Test fun disabledInlineCodeKeepsVisibleTagsBackslashesAndDelimiters() {
        val source = "`<ruby>漢<rt>かん</rt></ruby>` `${'$'}x_i^2${'$'}` `\\(y^2\\)` `\\ce{H2O}` `/t͡ʃ/`"
        val body = nativeAcademicMarkup(markup(source, enabled = false))!!
        assertTrue(body.select("ruby,.ipa,.prose-math").isEmpty())
        listOf("<ruby>漢<rt>かん</rt></ruby>", "${'$'}x_i^2${'$'}", "\\(y^2\\)", "\\ce{H2O}", "/t͡ʃ/").forEach { assertTrue(body.text(), body.text().contains(it)) }
        assertTrue(body.select("code.academic-source").size >= 3)
    }

    @Test fun complexLayoutsStayOnTheExistingTypesetter() {
        listOf("<vertical>古文</vertical>", "<note>校注</note>", "\\ce{H2O}").forEach {
            assertNull(it, nativeAcademicMarkup(markup(it)))
        }
    }

    @Test fun displayMathKeepsSurroundingTextAndFormattingInNativeRuns() {
        val body = nativeAcademicMarkup(markup("**前文** ${'$'}${'$'}x^2${'$'}${'$'} *后文*"))!!
        val original = body.outerHtml()
        val runs = nativeAcademicRuns(body.childNodes())
        assertEquals(3, runs.size)
        assertEquals("x^2", (runs[1] as NativeAcademicRun.Formula).source)
        assertTrue((runs[0] as NativeAcademicRun.Text).nodes.joinToString("") { it.outerHtml() }.contains("<strong>前文</strong>"))
        assertTrue((runs[2] as NativeAcademicRun.Text).nodes.joinToString("") { it.outerHtml() }.contains("<em>后文</em>"))
        assertEquals(original, body.outerHtml())
    }
}
