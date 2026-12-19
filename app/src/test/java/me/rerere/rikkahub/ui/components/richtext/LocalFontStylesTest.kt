package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.theme.SymbolFontFamilies
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LocalFontStylesTest {
    private fun safe(source: String, mode: MarkdownRenderMode = MarkdownRenderMode.STANDARD) = Jsoup.parseBodyFragment(
        academicProseHtml(buildMarkdownDocument(source, mode).body().childNodes(), LinguisticRenderingSettings(), true))
    private fun native(source: String): AnnotatedString {
        val nodes = safe(source).body().childNodes()
        return buildAnnotatedString {
            nodes.forEach { appendHtmlInlineNode(it, lightColorScheme(), mutableMapOf(), Density(1f), TextStyle(fontSize = 16.sp), false, {}, false) }
        }
    }

    @Test fun `local markup is prose for both user and assistant and preserves adjacent Markdown`() {
        val source = "普通正文，<span data-font=\"caveat\">A **bold** [link](https://example.test) note</span>，普通正文。"
        for (mode in MarkdownRenderMode.entries) {
            val doc = safe(source, mode)
            assertTrue(doc.select("span[data-font=caveat]").isEmpty())
            assertNotNull("$mode ${doc.html()}", doc.selectFirst("strong"))
            assertEquals("https://example.test/", doc.selectFirst("a")?.attr("href"))
            assertTrue(doc.text().startsWith("普通正文，")); assertTrue(doc.text().endsWith("，普通正文。"))
            assertTrue(doc.select("pre").isEmpty())
        }
        for ((source, selector) in listOf(
            "<span data-font='caveat'>整段文字</span>" to "p",
            "- <span data-font='caveat'>列表</span>" to "li",
            "> <span data-font='caveat'>引用</span>" to "blockquote p",
            "| A |\n| --- |\n| <span data-font='caveat'>表格</span> |" to "td",
        )) for (mode in MarkdownRenderMode.entries) {
            // Compose owns the block containers; the academic sanitizer receives
            // their inline children, not the complete list/table document.
            val block = buildMarkdownDocument(source, mode).selectFirst(selector)
            assertNotNull("$mode $source", block)
            val nodes = block!!.childNodes()
            val clean = Jsoup.parseBodyFragment(academicProseHtml(nodes, LinguisticRenderingSettings(), true))
            assertNotNull("$mode $source", clean.selectFirst("[data-font]"))
            val text = buildAnnotatedString {
                nodes.forEach { appendHtmlInlineNode(it, lightColorScheme(), mutableMapOf(), Density(1f), TextStyle(fontSize = 16.sp), false, {}, false) }
            }
            assertEquals("$mode $source", 1, text.getStringAnnotations(LOCAL_FONT_TAG, 0, text.length).size)
        }
    }

    @Test fun `concrete font changes only selected ranges and retains Unicode and link offsets`() {
        val text = native("𠮷前<span data-font='caveat'>外<span data-font='body'>内</span>外</span>后 [<span data-font='Caveat'>链接🫫</span>](https://example.test)")
        val result = text.withLocalFontStyles(FontFamily.Cursive)
        assertEquals(text.text, result.text)
        assertEquals(text.getLinkAnnotations(0, text.length), result.getLinkAnnotations(0, result.length))
        fun family(character: String) = result.spanStyles.last { result.text.indexOf(character) in it.start until it.end && it.item.fontFamily != null }.item.fontFamily
        assertTrue(result.spanStyles.none { it.item.fontFamily != null })
        assertTrue(result.spanStyles.none { it.item.fontFamily != null && it.start == 0 })
        assertEquals(1, result.getLinkAnnotations(0, result.length).size)
    }

    @Test fun `unknown font names fall back and author CSS cannot become a local font source`() {
        assertNull(LocalFontStyles.resolve("https://evil.test/font.ttf"))
        assertEquals(LocalFontStyle.CAVEAT, LocalFontStyles.resolve("Caveat"))
        val doc = safe("前 <span data-font='https://evil.test/font.ttf'>文字</span> 后")
        assertTrue(doc.select("[data-font]").isEmpty())
        assertEquals("前 文字 后", doc.text())
        assertTrue(doc.select("[style],[src],[onload]").isEmpty())
        val untrusted = "前 <span data-font='caveat' style='font-family:url(https://evil.test/x)' onclick='alert(1)'>文字</span> 后"
        assertTrue(safe(untrusted).select("[style],[onclick]").isEmpty())
    }

    @Test fun `font markers in code do not activate or steal a closing tag from surrounding prose`() {
        val literal = "<span data-font='caveat'>source</span>"
        assertTrue(localFontTagOffsets("`$literal`").isEmpty())
        assertTrue(safe("`$literal`").select("[data-font]").isEmpty())
        val fencedFont = "```html\n$literal\n```"
        assertTrue(localFontTagOffsets(fencedFont).isEmpty())
        val restoredFence = buildMarkdownDocument(fencedFont)
        assertTrue(restoredFence.select("pre,code").isEmpty())
        assertTrue(restoredFence.body().text().contains("source"))
        val source = "<span data-font='caveat'>前 `</span>` 后</span>"
        assertEquals(2, localFontTagOffsets(source).size)
        assertTrue(safe(source).select("[data-font]").isEmpty())
        assertTrue(safe(source).selectFirst("code")!!.text().contains("</span>"))
    }

    @Test fun `fence containing only valid local font prose is rendered while mixed source stays code`() {
        val source = "```html\n<span data-font=\"caveat\">A handwritten note</span>\n```"
        val rendered = buildMarkdownDocument(source)
        assertTrue(rendered.select("pre,code").isEmpty())
        assertTrue(rendered.body().text().contains("A handwritten note"))

        val plainText = "~~~plaintext\n<span data-font=\"lxgw-wenkai-gb\" lang=\"zh-Hans\">中文正文</span>\n~~~"
        val prose = buildMarkdownDocument(plainText)
        assertTrue(prose.select("pre,code").isEmpty())
        assertTrue(prose.body().text().contains("中文正文"))

        for (mixed in listOf(
            "```html\n<div><span data-font=\"caveat\">A note</span></div>\n```",
            "```html\n<span data-font=\"caveat\">A note</span>\n<script>alert(1)</script>\n```",
        )) assertEquals(1, buildMarkdownDocument(mixed).select("pre code").size)
    }

    @Test fun `html and plaintext fences with ordinary prose around regional font spans are restored`() {
        for ((source, tail) in listOf(
            "```html\n普通正文，<span data-font=\"lxgw-wenkai-gb\" lang=\"zh-Hans\">中文正文</span>，正文继续。\n```" to "正文继续",
            "~~~plaintext\n<p>普通正文 <span data-font='lxgw-wenkai-gb' lang='zh-Hans'>中文正文</span> 继续正文。</p>\n~~~" to "继续正文",
        )) {
            val doc = buildMarkdownDocument(source)
            assertTrue("${doc.html()}", doc.select("pre,code").isEmpty())
            assertTrue(doc.body().text().contains("普通正文"))
            assertTrue("${doc.body().text()}", doc.body().text().contains(tail))
            assertTrue(doc.select("[data-font]").isNotEmpty())
        }
        for (unsafe in listOf(
            "```html\n<p>before</p><script>alert(1)</script><span data-font='klee-one' lang='ja'>日本語</span>\n```",
            "```html\n<p>普通正文 <span data-font='unknown-font'>文本</span></p>\n```",
        )) assertEquals(1, buildMarkdownDocument(unsafe).select("pre code").size)
    }

    @Test fun `regional font ranges retain sentence language across Markdown inline boundaries`() {
        val source = Jsoup.parseBodyFragment("<p>これは <strong>漢字</strong> です。简体中文。</p>").body().childNodes()
        val rendered = Jsoup.parseBodyFragment(academicProseHtml(
            source,
            LinguisticRenderingSettings(),
            math = true,
            regionalFonts = RegionalFontPreferences(
                simplifiedChinese = LocalFontStyle.WENKAI_GB.id,
                traditionalChinese = LocalFontStyle.WENKAI_TC.id,
                japanese = LocalFontStyle.KLEE_ONE.id,
            ),
            appLanguageTag = "zh-Hans-CN",
        ))
        assertTrue(rendered.select(".rikka-local-font-klee-one").text().contains("漢字"))
        assertTrue(rendered.select(".rikka-local-font-lxgw-wenkai-gb").text().contains("简体中文"))
        assertFalse(rendered.select(".rikka-local-font-klee-one").text().contains("简体中文"))
    }

    @Test fun `native local styles respect literal and inline-object islands`() {
        val text = buildAnnotatedString {
            pushStringAnnotation(LOCAL_FONT_TAG, "caveat")
            append("A"); withChatLiteral { append("code") }
            pushStringAnnotation("androidx.compose.foundation.text.inlineContent", "fixture"); append("X"); pop()
            append("B"); pop()
        }
        val result = text.withLocalFontStyles(FontFamily.Serif)
        assertEquals(text.text, result.text)
        assertTrue(result.spanStyles.isEmpty())
        assertEquals(text.getStringAnnotations(0, text.length), result.getStringAnnotations(0, result.length).filter { it.tag != RESOLVED_LOCAL_FONT_TAG })
    }

    @Test fun `font mapping does not alter the old Unicode symbol and handwriting strategy`() {
        val fonts = SymbolFontFamilies(FontFamily.Serif, FontFamily.Monospace, FontFamily.Cursive)
        val original = AnnotatedString("外语 art 𝓐 → 🫫 中文 日本語")
        assertSame(original, original.withLocalFontStyles(FontFamily.SansSerif))
        assertEquals(original.withSymbolFontFallback(fonts), original.withLocalFontStyles(FontFamily.SansSerif).withSymbolFontFallback(fonts))
        assertEquals("RikkaCaveat,system-ui,RikkaEmoji,sans-serif", ChatFontFamily.HANDWRITING.toProseCssFont())
    }

    @Test fun `tool discovery publishes concrete fonts with descriptions and versions`() = runBlocking {
        val tools = createRenderingTools()
        val query = tools.single { it.name == LIST_RENDERERS_TOOL_NAME }
        val data = Json.parseToJsonElement((query.execute(buildJsonObject { put("renderer", "inline_font") }).single() as UIMessagePart.Text).text).jsonObject
        val contract = data["local_fonts"]!!.jsonObject
        assertFalse(contract["changes_global_settings"]!!.jsonPrimitive.boolean)
        assertFalse(contract["external_fonts"]!!.jsonPrimitive.boolean)
        val fonts = contract["fonts"]!!.jsonArray
        assertEquals(LocalFontStyle.entries.map { it.id }, fonts.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        assertEquals("2.000", fonts.first().jsonObject["version"]!!.jsonPrimitive.content)
        assertTrue(fonts.first().jsonObject["description"]!!.jsonPrimitive.content.contains("Latin"))
        assertFalse("styles" in contract)
        assertEquals("", query.systemPrompt(Model(), emptyList()))
        assertTrue(data["renderers"]!!.jsonArray.single().jsonObject["notes"]!!.jsonPrimitive.content.contains("never global settings"))
        assertTrue(runCatching { parseRenderRequest(buildJsonObject { put("renderer", "inline_font"); put("source", "```html\n<span data-font='mono'>literal</span>\n```") }) }.isFailure)
    }

    @Test fun `ordinary categories generic handwriting and uninstalled candidates never select a font`() {
        for (id in listOf("body", "sans", "serif", "mono", "handwriting", "手写", "等宽", "Klee One", "not-installed-font")) {
            assertNull(id, LocalFontStyles.resolve(id))
            val source = "前<span data-font='$id'>𠮷 e\u0301 か\u3099</span>后"
            val text = native(source)
            assertEquals("前𠮷 e\u0301 か\u3099后", text.text)
            assertTrue(id, text.withLocalFontStyles(FontFamily.Cursive).spanStyles.none { it.item.fontFamily != null })
            assertTrue(id, runCatching { parseRenderRequest(buildJsonObject { put("renderer", "inline_font"); put("source", source) }) }.isFailure)
        }
        assertEquals("inline_font", parseRenderRequest(buildJsonObject {
            put("renderer", "inline_font"); put("source", "普通正文，<span data-font='caveat'>note</span>。")
        }).renderer.id)
    }

    @Test fun `produce production pages for native and whole-message preview`() {
        val dir = File("build/reports/local-fonts").apply { mkdirs() }
        val source = "前文 <span data-font=\"caveat\">Handwritten Café</span> 𝓐 🫫 后文。\n\n" +
            "<span data-font=\"caveat\">外层 Caveat <span data-font=\"body\">Inherited local font</span> outer</span>\n\n" +
            "<span data-font=\"caveat\">Linked **bold** [link](https://example.test/font)</span>。\n\n" +
            "<span data-font=\"constructor\">Unknown fallback</span> 𠮷 e\u0301 か\u3099。\n\n" +
            "<span data-font=\"serif\">Removed serif</span> <span data-font=\"mono\">Removed mono</span> " +
            "<span data-font=\"handwriting\">Removed generic</span>\n\n" +
            "<span data-font=\"caveat\">普通 `code 𝓐 🫫` 继续</span>。\n\n" +
            "<ruby>漢<rt>かん</rt></ruby> /t͡ʃ/ ${'$'}x^2${'$'}。"
        for (dark in listOf(false, true)) for (font in listOf(ChatFontFamily.DEFAULT, ChatFontFamily.HANDWRITING, ChatFontFamily.MONOSPACE)) for (emoji in listOf(false, true)) {
            val name = "${if (dark) "dark" else "light"}-${font.name.lowercase()}-${if (emoji) "bundled" else "system"}"
            val colors = if (dark) darkColorScheme() else lightColorScheme()
            dir.resolve("$name.html").writeText(buildAcademicProsePage(buildMarkdownDocument(source).body().childNodes(), LinguisticRenderingSettings(), true, colors, chatFont = font, bundledEmoji = emoji))
            dir.resolve("preview-$name.html").writeText(buildMarkdownPreviewHtml(File("src/main/assets/html/mark.html").readText(),
                source + "\n\n```html\n<span data-font=\"caveat\">literal fenced source</span>\n```", colors, chatFont = font, bundledEmoji = emoji))
        }
    }

    @Test fun `partial font annotations cannot split combination marks IVS or bind sequences`() {
        for (cluster in listOf("e\u0301", "辻\uDB40\uDD00", "ᚷ\u200dᚨ", "𛀆\u3099", "क्ष")) {
            val source = buildAnnotatedString {
                append(cluster)
                addStringAnnotation(LOCAL_FONT_TAG, "caveat", 0, 1)
            }
            assertEquals(cluster, source.withLocalFontStyles(FontFamily.Cursive).text)
            assertTrue(cluster, source.withLocalFontStyles(FontFamily.Cursive).spanStyles.isEmpty())
        }
        val complete = native("<span data-font='caveat'>linked word e\u0301</span>")
        val styled = complete.withLocalFontStyles(mapOf(LocalFontStyle.CAVEAT to FontFamily.Cursive))
        assertEquals(1, styled.spanStyles.count { it.item.fontFamily == FontFamily.Cursive })
        assertEquals(complete.text, styled.text)
    }

    @Test fun `cross DOM font boundaries fall back without dropping text or links`() {
        for ((source,expected) in listOf(
            "<span data-font='caveat'>e</span>\u0301" to "e\u0301",
            "<span data-font='caveat'>辻</span>\uDB40\uDD00" to "辻\uDB40\uDD00",
            "ᚷ<span data-font='caveat'>\u200dᚨ</span>" to "ᚷ\u200dᚨ",
        )) {
            val doc = safe(source)
            assertEquals(expected, doc.text())
            assertTrue(source, doc.select("[data-font]").isEmpty())
        }
    }
}
