package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Base64

class AcademicInlineCodeTest {
    private fun rendered(
        source: String,
        mode: MarkdownRenderMode,
        settings: LinguisticRenderingSettings = LinguisticRenderingSettings(),
        math: Boolean = true,
    ): Document = Jsoup.parseBodyFragment(academicProseHtml(
        buildMarkdownDocument(source, mode).body().childNodes(), settings, math,
    ))

    @Test fun explicitNotationRendersInsideInlineCodeForBothMessageRoles() {
        val source = "前文 `<ruby>漢字<rt>かんじ</rt></ruby> /t͡ʃ/ ${'$'}x_i^2${'$'} " +
            "<app><lem>春</lem><rdg wit=\"#A\">花</rdg></app> <note n=\"1\">注释</note>` 后文"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode)
            assertEquals("かんじ", doc.selectFirst("ruby rt")!!.text())
            assertEquals("/t͡ʃ/", doc.selectFirst(".ipa")!!.text())
            assertEquals("x_i^2", doc.selectFirst(".prose-math")!!.wholeText())
            assertEquals(2, doc.select("details.apparatus").size)
            assertTrue(doc.text().contains("A：花"))
            assertTrue(doc.text().contains("前文")); assertTrue(doc.text().contains("后文"))
            assertTrue(doc.select("code ruby,code .ipa,code .prose-math,code details").isEmpty())
        }
    }

    @Test fun verticalTcyAndEditorialFragmentsKeepTheirLayout() {
        val source = "`<vertical lang=\"ja\"><ruby>古語<rt>こご</rt></ruby><tcy>12</tcy>ゐゑ</vertical>`\n\n" +
            "`<tcy>34</tcy><unclear>疑</unclear><supplied>補</supplied><gap extent=\"二字\"/><lb/>末`"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode)
            assertNotNull(doc.selectFirst(".vertical-rl[lang=ja] ruby"))
            assertEquals(listOf("12", "34"), doc.select(".tcy").map { it.text() })
            assertEquals("疑", doc.selectFirst(".unclear")!!.text())
            assertTrue(doc.text().contains("〔補〕")); assertTrue(doc.text().contains("〔缺文二字〕"))
            assertEquals(1, doc.select("br").size)
        }
    }

    @Test fun mathDelimitersChemistryAndMultipleBackticksAreSupported() {
        val source = "`${'$'}a+b${'$'}` `\\(c^2\\)` `\\[\\frac{1}{2}\\]` " +
            "`\\ce{H2O}` `\\pu{10 kJ}` `` ${'$'}z${'$'} and `tick` ``"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode)
            assertEquals(listOf("a+b", "c^2", "\\frac{1}{2}", "\\ce{H2O}", "\\pu{10 kJ}", "z"),
                doc.select(".prose-math").map { it.wholeText() })
            assertEquals(1, doc.select(".display-math").size)
            assertEquals(" and `tick`", doc.select("code").last()!!.wholeText())
        }
    }

    @Test fun surroundingCodeRetainsSpacesEntitiesAndMarkdownPunctuation() {
        val literal = "*bold*  &amp; <b>literal</b> https://example.org/x #12ABEF "
        val source = "`$literal${'$'}x^2${'$'}  suffix`"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode)
            assertEquals(literal, doc.select("code")[0].wholeText())
            assertEquals("  suffix", doc.select("code")[1].wholeText())
            assertTrue(doc.select("a,b,strong,.hex-swatch,.quote-accent").isEmpty())
            assertEquals("x^2", doc.selectFirst(".prose-math")!!.text())
        }
    }

    @Test fun fencesDestinationsAndHtmlLiteralRegionsRemainSource() {
        val notation = "<ruby>漢<rt>かん</rt></ruby> ${'$'}x${'$'}"
        val sources = listOf(
            "```text\n`$notation`\n```", "~~~text\n`$notation`\n~~~",
            "    `$notation`", "> ```text\n> `$notation`\n> ```",
            "[link](https://example.org/`${'$'}x${'$'}`)",
            "<code>`$notation`</code>", "<pre>`$notation`</pre>",
            "<samp>`$notation`</samp>", "<kbd>`$notation`</kbd>",
        )
        sources.forEach { source -> assertEquals(source, promoteAcademicInlineCode(source)) }
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = buildMarkdownDocument(sources[0], mode)
            assertTrue(doc.select("[$ACADEMIC_SOURCE]").isEmpty())
            assertEquals("`$notation`", doc.selectFirst("pre code")!!.wholeText().trimEnd())
        }
    }

    @Test fun plainEscapedAndUnfinishedCodeIsNotPromoted() {
        val sources = listOf(
            "`val count = 1`", "`<ruby>漢<rt>かん`", "`${'$'}x`", "`\\${'$'}x\\${'$'}`",
            "`<unknown>text</unknown>`", "`/tmp/`", "`<ruby>漢<rt>かん</rt></ruby>",
            "\\`<ruby>漢<rt>かん</rt></ruby>\\`",
        )
        sources.forEach { source -> assertEquals(source, promoteAcademicInlineCode(source)) }
        assertEquals("plain", buildMarkdownDocument("`plain`").selectFirst("code")!!.wholeText())
    }

    @Test fun existingRenderingSwitchesStillControlPromotedNotation() {
        val disabled = LinguisticRenderingSettings(ipa = false, ruby = false, literary = false)
        val source = "`<ruby>漢<rt>かん</rt></ruby> /ɐ/ ${'$'}x^2${'$'} <vertical>古文</vertical><note>注</note><tcy>12</tcy>`"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode, disabled, math = false)
            assertTrue(doc.select("ruby,.ipa,.prose-math,.vertical-rl,.tcy,details").isEmpty())
            listOf("漢", "かん", "/ɐ/", "x^2", "古文", "注").forEach { assertTrue(doc.text(), doc.text().contains(it)) }
        }
    }

    @Test fun promotionKeepsAuthorScriptsImagesAndHandlersInert() {
        val source = "`<ruby onclick=\"fetch('https://bad.test')\">漢<rt>かん<img src=\"https://bad.test/a\"></rt></ruby> " +
            "<script>alert(1)</script> <img src=\"https://bad.test/b\"> ${'$'}x${'$'}`"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode)
            assertEquals("かん", doc.selectFirst("ruby rt")!!.text().substringBefore("<img"))
            assertTrue(doc.select("script,img,[onclick],[src]").isEmpty())
            assertTrue(doc.select("code").text().contains("<script>alert(1)</script>"))
        }
    }

    @Test fun wholeMessagePreviewUsesTheSameFragmentsAndKeepsOriginalFallback() {
        val source = "`<ruby>漢<rt>かん</rt></ruby> ${'$'}x^2${'$'} <tcy>12</tcy>`"
        val template = "fragments={{ACADEMIC_FRAGMENTS_JSON}}\nmarkdown={{MARKDOWN_BASE64}}"
        listOf(lightColorScheme(), darkColorScheme()).forEach { colors ->
            val preview = buildMarkdownPreviewHtml(template, source, colors)
            val json = Json.parseToJsonElement(preview.substringAfter("fragments=").substringBefore('\n')).jsonPrimitive.content
            val fragments = Json.parseToJsonElement(json).jsonObject
            val doc = Jsoup.parseBodyFragment(fragments.values.joinToString("") { it.jsonPrimitive.content })
            assertNotNull(doc.selectFirst("ruby rt")); assertNotNull(doc.selectFirst(".prose-math"))
            assertEquals("12", doc.selectFirst(".tcy")!!.text())
            val markdown = String(Base64.getDecoder().decode(preview.substringAfter("markdown=")), Charsets.UTF_8)
            assertFalse(markdown.contains('`'))
            assertTrue(fragments.keys.all { markdown.contains(it) })
        }
        val html = buildMarkdownPreviewHtml(File("src/main/assets/html/mark.html").readText(), source, darkColorScheme())
        assertEquals(source, Jsoup.parse(html).getElementById("preview-fallback")!!.wholeText())
    }

    @Test fun repeatedPreprocessingIsStableAndOversizedCodeStaysLiteral() {
        val source = "A `${'$'}x${'$'}` B `<ruby>漢<rt>かん</rt></ruby>` C"
        val prepared = promoteAcademicInlineCode(source)
        assertNotEquals(source, prepared)
        assertEquals(prepared, promoteAcademicInlineCode(prepared))
        val oversized = "`" + "x".repeat(MAX_PROSE_FRAGMENT) + " ${'$'}x${'$'}`"
        assertEquals(oversized, promoteAcademicInlineCode(oversized))
    }

    @Test fun literalHtmlOpeningInsideCodeDoesNotHideLaterNotation() {
        val source = "`<code>` followed by `${'$'}x^2${'$'}`"
        MarkdownRenderMode.entries.forEach { mode ->
            val doc = rendered(source, mode)
            assertEquals("<code>", doc.selectFirst("code")!!.wholeText())
            assertEquals("x^2", doc.selectFirst(".prose-math")!!.text())
        }
    }

    @Test fun inlineSyntaxTreesUseTheExistingBoundedRenderer() {
        val json = """{"version":1,"root":{"label":"S","children":[{"label":"NP"},{"label":"VP"}]}}"""
        val source = "`<syntax-tree>$json</syntax-tree>`"
        MarkdownRenderMode.entries.forEach { mode ->
            assertNotNull(rendered(source, mode).selectFirst(".syntax-tree[data-spec]"))
        }
    }
}
