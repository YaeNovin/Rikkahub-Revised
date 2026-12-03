package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.data.ai.tools.creativeTextMarkdown
import org.junit.Assert.*
import org.junit.Test

class CandidateBlocksTest {
    private val sample = """<details data-rikka-candidates="1" data-purpose="小镇名称">
<summary>名字候选</summary>

- [青岚](#rk-candidate) — **青色山岚**
- [星禾](#rk-candidate)

| 词 | 释义 |
| --- | --- |
| 青岚 | ~~旧名~~ 新名 |

</details>"""

    @Test fun `complete blocks preserve surrounding prose and real GFM`() {
        val source = "前文\n\n$sample\n\n后文"
        val doc = buildMarkdownDocument(source)
        val element = doc.selectFirst("div[$CANDIDATE_SOURCE]")!!
        val block = candidateBlock(element)!!
        assertEquals("小镇名称", block.purpose)
        assertEquals("名字候选", block.title)
        assertTrue(doc.text().contains("前文")); assertTrue(doc.text().contains("后文"))
        val inner = buildMarkdownDocument(prepareCandidateMarkdown(block.markdown))
        assertEquals(2, inner.select("li").size)
        assertEquals("青色山岚", inner.selectFirst("strong")!!.text())
        assertNotNull(inner.outerHtml(), inner.selectFirst("del,s,strike,span.user-del"))
        assertEquals("旧名", inner.selectFirst("del,s,strike,span.user-del")!!.text())
        assertEquals(1, inner.select("table").size)
        assertEquals(listOf("青岚", "星禾"), inner.select("a").map { candidateValue(it.attr("href")) })
    }

    @Test fun `fences inline examples ordinary details and incomplete wrappers are inert`() {
        for (source in listOf("```html\n$sample\n```", "`$sample`", sample.removeSuffix("</details>"),
            sample.replace("data-rikka-candidates=\"1\"", "data-rikka-candidates=\"2\""),
            sample.replace("data-rikka-candidates=\"1\" ", ""))) {
            assertEquals(source, protectCandidateBlocks(source))
        }
        assertTrue(buildMarkdownDocument(sample, MarkdownRenderMode.USER_MESSAGE).select("div[$CANDIDATE_SOURCE]").isEmpty())
    }

    @Test fun `only known attributes short purpose and complete unnested block are accepted`() {
        for (source in listOf(sample.replace("data-purpose", "onclick"), sample.replace("小镇名称", "x".repeat(81)),
            sample.replace("<summary>", "<summary onclick=\"x\">"), sample.replace("</summary>", "</summary><details>nested</details>"))) {
            assertNull(parseCandidateBlock(source))
        }
        assertNull(candidateValue("https://example.org"))
        assertNull(candidateValue(CANDIDATE_URI + "not base64"))
        assertNull(CandidateSelection("line\nbreak", "姓名").message())
        assertNull(CandidateSelection("名称", "\u202e伪装").message())
        assertEquals("已选择「青岚」作为小镇名称。", CandidateSelection("青岚", "小镇名称").message())
    }

    @Test fun `generator escapes labels without changing selection text`() {
        val texts = listOf("A&B [test] *name* #\\ end", "名\"字")
        val block = candidateBlock(buildMarkdownDocument(creativeTextMarkdown("城镇\"名称", texts)).selectFirst("div[$CANDIDATE_SOURCE]")!!)!!
        assertEquals("城镇\"名称", block.purpose)
        assertEquals(texts, buildMarkdownDocument(prepareCandidateMarkdown(block.markdown)).select("a").map { candidateValue(it.attr("href")) })
    }

    @Test fun `multiple dedicated blocks are independent`() {
        assertEquals(2, buildMarkdownDocument("$sample\n\n$sample").select("div[$CANDIDATE_SOURCE]").size)
    }

    @Test fun `ordinary marker links and code never become actions without group processing`() {
        assertEquals(CANDIDATE_LINK, buildMarkdownDocument("[plain](#rk-candidate)").selectFirst("a")!!.attr("href"))
        val code = "`[plain](#rk-candidate)`\n\n```md\n[x](#rk-candidate)\n```"
        assertEquals(code, prepareCandidateMarkdown(code))
    }

    @Test fun `tap bursts and busy conversations cannot send or interrupt another answer`() {
        var now = 1000L
        val sent = mutableListOf<String>()
        val gate = CandidateSendGate { now }
        val selection = CandidateSelection("青岚", "小镇名称")
        assertFalse(gate.send(selection, false, sent::add))
        assertTrue(gate.send(selection, true, sent::add))
        assertFalse(gate.send(selection, true, sent::add))
        now += 900
        assertFalse(gate.send(selection, false, sent::add))
        assertEquals(listOf("已选择「青岚」作为小镇名称。"), sent)
        assertTrue(gate.send(CandidateSelection("星禾", "人物名"), true, sent::add))
        assertEquals(2, sent.size)
    }

    @Test fun `Tracery Markdown presentation preserves native formatting instead of linking whole stories`() {
        val text = "**诗题**\n\n- 第一行\n- 第二行\n\n<ruby>春<rt>はる</rt></ruby>"
        val block = parseCandidateBlock(creativeTextMarkdown("短诗", listOf(text), candidates = false))!!
        val document = buildMarkdownDocument(block.markdown)
        assertEquals("诗题", document.selectFirst("strong")!!.text())
        assertEquals(2, document.select("li").size)
        assertTrue(document.select("a").isEmpty())
        assertFalse(block.markdown.contains("#rk-candidate"))
        assertFalse(block.markdown.contains("&lt;ruby"))
    }

    @Test fun `candidate links survive adjacent native Ruby and IPA`() {
        val markdown = prepareCandidateMarkdown("- [青岚](#rk-candidate) — <ruby>青<rt>qīng</rt></ruby> /ˈkæt/")
        val document = buildMarkdownDocument(markdown)
        // HtmlInlineGroup receives the list item's inline children, not the outer <ul>.
        val html = academicProseHtml(document.selectFirst("li")!!.childNodes(), me.rerere.rikkahub.data.render.LinguisticRenderingSettings(), true)
        val prose = org.jsoup.Jsoup.parseBodyFragment(html)
        assertEquals("青岚", candidateValue(prose.selectFirst("a")!!.attr("href")))
        assertEquals("qīng", prose.selectFirst("rt")!!.text())
    }

    @Test fun `long Chinese folds survive UTF8 base64 expansion`() {
        val block = creativeTextMarkdown("文章", listOf("中文正文".repeat(3500)), candidates = false)
        val element = buildMarkdownDocument(block).selectFirst("div[$CANDIDATE_SOURCE]")!!
        assertTrue(element.attr(CANDIDATE_SOURCE).length > 45000)
        assertEquals(14000, candidateBlock(element)!!.markdown.length)
    }

    @Test fun `Lexicon gloss is beside the candidate and is never included in the selected value`() {
        val block = parseCandidateBlock(creativeTextMarkdown("姓名",listOf("Aelyn"),descriptions=listOf("月 [测试] **银**")))!!
        val doc = buildMarkdownDocument(prepareCandidateMarkdown(block.markdown))
        assertEquals("Aelyn",candidateValue(doc.selectFirst("a")!!.attr("href")))
        assertTrue(doc.outerHtml(),doc.text().contains("月 [测试] **银**"))
        assertTrue(doc.select("span[$ACADEMIC_SOURCE]").isEmpty())
    }
}
