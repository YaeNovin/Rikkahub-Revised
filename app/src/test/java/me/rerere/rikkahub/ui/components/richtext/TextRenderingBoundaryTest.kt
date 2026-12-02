package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class TextRenderingBoundaryTest {
    private val dollar = '$'
    private fun rendered(source: String, mode: MarkdownRenderMode = MarkdownRenderMode.STANDARD) = Jsoup.parseBodyFragment(
        academicProseHtml(buildMarkdownDocument(source, mode).body().childNodes(), LinguisticRenderingSettings(), true))
    private fun formulas(source: String, mode: MarkdownRenderMode = MarkdownRenderMode.STANDARD): List<String> {
        val doc = buildMarkdownDocument(source, mode)
        return doc.select("[$ACADEMIC_SOURCE]").flatMap { marker ->
            Jsoup.parseBodyFragment(academicProseHtml(listOf(marker), LinguisticRenderingSettings(), true))
                .select(".prose-math").map { it.wholeText() }
        }
    }

    @Test fun unicodeArrowsAndNonLinguisticSymbolsNeverActivateMath() {
        val symbols = listOf("→ ← ↔ ⇒ ⇔ ↗ ↘ ↑ ↓ ↦ ⟶ ⟷ ⇧ ➜ ➡️", "± × ÷ ≤ ≥ ≠ ∞ ∑ ∫ √ ∈ ∅", "• · … — – ※ § ¶ † ‡ ★ ☆ ✓ ✔️",
            "𝓐 𝔄 𝕬 ℬ 𝐀 𝙰", "中文 English Ελληνικά Кириллица العربية עברית देवनागरी 日本語 한글", "a/b C:\\work\\test /tmp/log.txt")
        for (mode in MarkdownRenderMode.entries) for (text in symbols) {
            val doc = rendered("前文 $text 后文", mode)
            assertTrue(text, doc.select(".prose-math,.display-math").isEmpty())
            assertEquals("前文 $text 后文", doc.text())
        }
    }

    @Test fun currencyAndUnmatchedDollarsNeverStealTheNextArrowFormula() {
        val source = "价格 ${dollar}5，方向 ${dollar}\\rightarrow${dollar}，预算 ${dollar}10，结束。"
        for (mode in MarkdownRenderMode.entries) {
            val doc = rendered(source, mode)
            assertEquals(listOf("\\rightarrow"), doc.select(".prose-math").map { it.wholeText() })
            assertTrue(doc.text(), doc.text().contains("价格 ${dollar}5，方向"))
            assertTrue(doc.text(), doc.text().contains("预算 ${dollar}10，结束。"))
        }
        assertTrue(rendered("预算 ${dollar}5 → ${dollar}10，后文").select(".prose-math").isEmpty())
    }

    @Test fun mismatchedDollarRunsAndTableBoundariesNeverBecomeMath() {
        val cases = listOf("前 ${dollar}x ${dollar}${dollar} 后", "前 ${dollar}${dollar}x${dollar} 后", "前 ${dollar}${dollar}${dollar}abc${dollar}${dollar}${dollar} 后",
            "| A | B |\n| --- | --- |\n| ${dollar}未闭合 → | 后面的正文${dollar} |")
        for (source in cases) {
            assertEquals(source, emptyList<String>(), formulas(source))
        }
    }

    @Test fun arrowFormulasAffectOnlyTheirDelimitedPartAcrossProseContainers() {
        val formula = "${dollar}A \\rightarrow B${dollar}"
        for (source in listOf("前文 $formula 后文", "**前文 $formula 后文**", "~~前文 $formula 后文~~", "`before $formula after`",
            "- 前文 $formula 后文", "> 前文 $formula 后文", "| A |\n| --- |\n| 前文 $formula 后文 |")) {
            assertEquals(source, listOf("A \\rightarrow B"), formulas(source))
        }
    }

    @Test fun typographySurvivesBesideRubyAndFormulas() {
        for (mode in MarkdownRenderMode.entries) {
            val doc = rendered("<ruby>字<rt>zì</rt></ruby> <mark>标记→</mark> <u>下划线</u> <sup>上</sup> <sub>下</sub> <kbd>Ctrl →</kbd> **粗体** *斜体* ~~删除~~", mode)
            for (tag in listOf("ruby", "mark", "u", "sup", "sub", "kbd", "strong", "em", "s,del")) assertFalse("$mode $tag\n${doc.html()}", doc.select(tag).isEmpty())
            assertTrue(doc.select(".prose-math").isEmpty())
        }
    }

    @Test fun nestedTypographyKeepsItsOwnFormulaAndAnnotations() {
        for (mode in MarkdownRenderMode.entries) {
            val source = "前文 <mark>方向 ${dollar}\\rightarrow${dollar} <u><ruby>字<rt>zì</rt></ruby></u></mark> 后文"
            val doc = rendered(source, mode)
            assertEquals("\\rightarrow", doc.selectFirst("mark .prose-math")!!.text())
            assertEquals("zì", doc.selectFirst("mark u ruby rt")!!.text())
            assertTrue(doc.text().startsWith("前文")); assertTrue(doc.text().endsWith("后文"))
        }
    }

    @Test fun aTypographyTagAtTheStartOfALineIsNotAnHtmlCodePanel() {
        val source = "<mark>标记 <u>下划线</u> <ruby>字<rt>zì</rt></ruby> ${dollar}A\\to B${dollar}</mark> **粗体**。"
        for (mode in MarkdownRenderMode.entries) {
            val doc = buildMarkdownDocument(source, mode)
            assertTrue(doc.html(), doc.select("pre").isEmpty())
            val prose = rendered(source, mode)
            assertNotNull("$mode\n${prose.html()}\n${preprocessMarkdownContent(source, mode)}", prose.selectFirst("mark u"))
            assertEquals("下划线", prose.selectFirst("mark u")!!.text())
            assertEquals("zì", prose.selectFirst("ruby rt")!!.text())
            assertEquals("A\\to B", prose.selectFirst(".prose-math")!!.text())
            assertEquals("粗体", prose.selectFirst("strong")!!.text())
        }
    }

    @Test fun codeLinksAndLiteralHtmlKeepTheirAuthoredDollarsAndArrows() {
        val source = "```text\n${dollar}\\rightarrow${dollar} → \\ce{H2O}\n```\n\n" +
            "[ref](https://example.test/${dollar}x${dollar}/arrow) <code>${dollar}x${dollar} →</code>"
        for (mode in MarkdownRenderMode.entries) {
            assertTrue(formulas(source, mode).isEmpty())
            val doc = buildMarkdownDocument(source, mode)
            assertEquals("${dollar}\\rightarrow${dollar} → \\ce{H2O}", doc.selectFirst("pre code")!!.wholeText().trimEnd())
            assertEquals("https://example.test/${dollar}x${dollar}/arrow", doc.selectFirst("a")!!.attr("href"))
        }
    }

    @Test fun invalidDollarsInPromotedCodeDoNotAcquireExtraBackslashes() {
        val source = "`amount ${dollar}5 ${dollar}\\to${dollar} suffix ${dollar}10`"
        val doc = rendered(source)
        assertEquals(listOf("\\to"), doc.select(".prose-math").map { it.wholeText() })
        assertTrue(doc.text().contains("amount ${dollar}5")); assertTrue(doc.text().contains("suffix ${dollar}10"))
        assertFalse(doc.text().contains("\\${dollar}"))
    }

    @Test fun explicitMathAndEscapedDelimitersKeepSeparateSemantics() {
        val source = "价格 \\${dollar}5 → \\${dollar}10；\\(A\\to B\\)；${dollar}x+1${dollar}；${dollar}${dollar}\\sum_{i=1}^n i${dollar}${dollar}"
        assertEquals(listOf("A\\to B", "x+1", "\\sum_{i=1}^n i"), formulas(source))
        val raw = "箭头 \\rightarrow、\\Leftarrow；x<=y /tmp/ 中文/English；${dollar}{HOME}"
        assertTrue(formulas(raw).isEmpty())
    }

    @Test fun unmatchedBackslashDelimitersDoNotJoinDifferentTableCells() {
        val source = "| A | B |\n| --- | --- |\n| \\(前文 → | 后文\\) |"
        assertTrue(formulas(source).isEmpty())
        assertEquals(2, buildMarkdownDocument(source).select("tbody td").size)
    }

    @Test fun preprocessingIsIdempotentAndKeepsCurrenciesAndArrowMathSeparate() {
        val source = "价格 ${dollar}5 → ${dollar}10；方向 ${dollar}\\rightarrow${dollar}，未知 ${dollar}x"
        val once = prepareProseMath(source)
        assertEquals(once, prepareProseMath(once))
        assertEquals(listOf("\\rightarrow"), formulas(source))
        assertTrue(rendered(source).text().contains("未知 ${dollar}x"))
    }

    @Test fun generatedSymbolBoundaryPages() {
        val source = "## 符号 → 正文\n\n" +
            "价格 ${dollar}5，方向 ${dollar}\\rightarrow${dollar}，预算 ${dollar}10，后文。\n\n" +
            "→ ← ↔ ⇒ ⇔ ↗ ↘ ↑ ↓ ↦ ⟶ ➡️ ± × ÷ ≤ ≥ ≠ ∞ • … — ※ § † ✓\n\n" +
            "<ruby>注<rt>zhù</rt></ruby> <mark>标记→</mark> <u>下划线</u> H<sub>2</sub>O x<sup>2</sup> <kbd>Ctrl →</kbd>。"
        val dir = java.io.File("build/reports/academic-prose").apply { mkdirs() }
        for ((theme, colors) in listOf("light" to androidx.compose.material3.lightColorScheme(), "dark" to androidx.compose.material3.darkColorScheme())) {
            dir.resolve("symbols-boundary-$theme.html").writeText(buildMarkdownPreviewHtml(java.io.File("src/main/assets/html/mark.html").readText(), source, colors))
        }
    }
}
