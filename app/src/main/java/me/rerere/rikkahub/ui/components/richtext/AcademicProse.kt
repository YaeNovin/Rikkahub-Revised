package me.rerere.rikkahub.ui.components.richtext

import java.util.Base64
import java.util.IdentityHashMap
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import me.rerere.rikkahub.data.render.RegionalFontPreferences
import me.rerere.rikkahub.data.render.regionalFontRanges
import me.rerere.rikkahub.utils.escapeHtml
import me.rerere.rikkahub.utils.webLinkUrl
import me.rerere.rikkahub.utils.takeTextClusters
import me.rerere.rikkahub.utils.textClusterRanges

internal const val ACADEMIC_SOURCE = "data-rikka-academic"
internal const val MAX_PROSE_FRAGMENT = 32768
internal val academicSourcePattern = Regex("""<(span|div) $ACADEMIC_SOURCE="[A-Za-z0-9+/=]+"></\1>""")
private val academicTags = Regex("""<(ruby|ipa|syntax-tree|vertical|app|choice|note|tcy|unclear|supplied|gap|lb|div)\b[^>]*>""", RegexOption.IGNORE_CASE)
private val inlineIpa = Regex("""(?<![\w/:\\])/(?!/)([^/\r\n<>`]{1,128})/(?![\w/])""")
private val ipaSymbols = Regex("[\u0250-\u02ff\u0300-\u036f\u1d00-\u1d7f]")
private val ipaTranscription = Regex("""[\p{IsLatin}\p{M}\u0250-\u02ff\u1d00-\u1d7f\u1d80-\u1dbf\u0300-\u036fθχβεɡ .ˈˌːˑ‿͜͡ⁿˡʰʲʷˠˤ˞↑↓↗↘\-]+""")

internal fun protectProseLiteralHtml(content: String): String {
    if (!content.contains("<code", true) && !content.contains("<samp", true)) return content
    val ranges = proseLiteralRanges(content)
    return Regex("""<(code|samp)\b[^>]*>[^\r\n]*?</\1\s*>""", RegexOption.IGNORE_CASE).replace(content) { match ->
        if (ranges.any { match.range.first in it && it.first != match.range.first }) match.value else {
            val ticks = "`".repeat(maxOf(1, (Regex("`+").findAll(match.value).maxOfOrNull { it.value.length } ?: 0) + 1))
            ticks + match.value + ticks
        }
    }
}

/** Opaque Markdown regions, including destinations and HTML attributes, never become notation. */
internal fun proseLiteralRanges(content: String, protectMath: Boolean = true, inlineContainers: MutableList<IntRange>? = null,
    referenceSyntax: MutableList<IntRange>? = null): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(content)
    val opaque = setOf(MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.CODE_SPAN,
        MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK,
        MarkdownElementTypes.LINK_DEFINITION, MarkdownElementTypes.IMAGE, MarkdownElementTypes.AUTOLINK)
    fun visit(node: org.intellij.markdown.ast.ASTNode) {
        if (node.type == MarkdownElementTypes.SHORT_REFERENCE_LINK || node.type == MarkdownElementTypes.FULL_REFERENCE_LINK)
            referenceSyntax?.add(node.startOffset until node.endOffset)
        if (node.type == MarkdownElementTypes.PARAGRAPH || node.type == org.intellij.markdown.flavours.gfm.GFMTokenTypes.CELL ||
            node.type.toString().startsWith("ATX_") || node.type.toString().startsWith("SETEXT_")) {
            inlineContainers?.add(node.startOffset until node.endOffset)
        }
        if (node.type in opaque || node.type == MarkdownTokenTypes.HTML_TAG ||
            (protectMath && node.type.toString() in setOf("INLINE_MATH", "BLOCK_MATH"))) {
            ranges += node.startOffset until node.endOffset
        } else node.children.forEach(::visit)
    }
    visit(tree)
    // Inline literal HTML can contain delimiters too. Do not interpret its contents.
    Regex("""<(code|pre|script|style|kbd)\b[^>]*>[\s\S]*?(?:</\1\s*>|$)""", RegexOption.IGNORE_CASE)
        .findAll(content).forEach { ranges += it.range }
    return ranges.sortedBy { it.first }
}

internal fun academicSourceMarker(source: String, block: Boolean): String {
    val encoded = Base64.getEncoder().encodeToString(source.toByteArray(Charsets.UTF_8))
    val tag = if (block) "div" else "span"
    return "<$tag $ACADEMIC_SOURCE=\"$encoded\"></$tag>"
}

/** Recognize complete, explicit academic markup only; never guess analysis or convert bare JSON. */
internal fun protectAcademicProse(content: String): String {
    if ('<' !in content) return content
    val ranges = proseLiteralRanges(content)
    val edits = mutableListOf<Pair<IntRange, String>>()
    var consumed = -1
    academicTags.findAll(content).forEach { opening ->
        val start = opening.range.first
        if (start <= consumed || ranges.any { start in it && it.first != start }) return@forEach
        val tag = opening.groupValues[1].lowercase()
        if (tag == "div" && !Regex("""(?:vertical-rl|vertical-lr)""").containsMatchIn(opening.value)) return@forEach
        val end = if (tag in setOf("gap", "lb") && opening.value.endsWith("/>")) opening.range.last else {
            Regex("""</$tag\s*>""", RegexOption.IGNORE_CASE).find(content, opening.range.last + 1)?.range?.last ?: return@forEach
        }
        if (end - start >= MAX_PROSE_FRAGMENT) return@forEach
        val source = content.substring(start, end + 1)
        edits += (start..end) to academicSourceMarker(source, tag in setOf("vertical", "div", "syntax-tree"))
        consumed = end
    }
    return StringBuilder(content).apply { edits.asReversed().forEach { (range, value) -> replace(range.first, range.last + 1, value) } }.toString()
}

/** IPA auto-detection requires distinctive IPA/combining characters. ASCII transcriptions use <ipa>. */
internal fun decorateInlineIpa(content: String): String {
    if ('/' !in content || !ipaSymbols.containsMatchIn(content)) return content
    val ranges = proseLiteralRanges(content)
    return inlineIpa.replace(content) { match ->
        if (ranges.any { match.range.first in it } || !ipaSymbols.containsMatchIn(match.groupValues[1]) ||
            !ipaTranscription.matches(match.groupValues[1]) || match.groupValues[1].trim().split(Regex("\\s+")).size > 8) match.value
        else {
            val encoded = Base64.getEncoder().encodeToString(match.value.toByteArray(Charsets.UTF_8))
            academicSourceMarker("<ipa data-ipa-source=\"$encoded\">${match.groupValues[1].escapeHtml()}</ipa>", false)
        }
    }
}

internal fun academicSource(element: Element): String? = element.attr(ACADEMIC_SOURCE).takeIf { it.length in 1..(MAX_PROSE_FRAGMENT * 4) }?.let {
    runCatching { String(Base64.getDecoder().decode(it), Charsets.UTF_8) }.getOrNull()?.takeIf { text -> text.length <= MAX_PROSE_FRAGMENT }
}

internal fun hasAcademicProse(element: Element): Boolean = element.hasAttr(ACADEMIC_SOURCE) ||
    element.select("[$ACADEMIC_SOURCE], span.math").isNotEmpty()

internal fun academicMathSource(element: Element): String? {
    val encoded = element.attr("data-math-source").takeIf { it.length in 1..(MAX_PROSE_FRAGMENT * 4) } ?: return null
    return runCatching { String(Base64.getDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()
        ?.takeIf { it.isNotEmpty() && it.length <= MAX_PROSE_FRAGMENT }
}

internal data class AcademicNotePreview(val title: String, val markup: String)

/** Rebuild from the bounded original TEI source, never from typeset KaTeX DOM or bridge HTML. */
internal fun academicNotePreview(encodedSource: String, settings: LinguisticRenderingSettings, math: Boolean): AcademicNotePreview? {
    if (encodedSource.length !in 1..(MAX_PROSE_FRAGMENT * 4)) return null
    val source = runCatching { String(Base64.getDecoder().decode(encodedSource), Charsets.UTF_8) }.getOrNull() ?: return null
    if (source.length > MAX_PROSE_FRAGMENT) return null
    val original = Jsoup.parseBodyFragment(source).body().children().singleOrNull() ?: return null
    if (original.normalName() !in setOf("app", "choice", "note")) return null
    val safe = Jsoup.parseBodyFragment(academicProseHtml(listOf(original), settings, math)).apply {
        outputSettings().prettyPrint(false)
    }
    val details = safe.selectFirst("details.apparatus") ?: return null
    val summary = details.children().firstOrNull { it.normalName() == "summary" } ?: return null
    val title = summary.text().takeTextClusters(240)
    summary.remove()
    return AcademicNotePreview(title, details.html())
}

/** Rebuild an allowlisted DOM. Original style, URLs, event handlers and namespace declarations never survive. */
internal fun academicProseHtml(nodes: List<Node>, settings: LinguisticRenderingSettings, math: Boolean,
    decorations: ChatInlineOptions = ChatInlineOptions(),
    regionalFonts: RegionalFontPreferences = RegionalFontPreferences(),
    appLanguageTag: String = ""): String {
    // Pretty printing collapses consecutive spaces in code fragments and annotated prose.
    val output = Document("").apply { outputSettings().prettyPrint(false) }.appendElement("div")
    data class RegionalTextLeaf(val node: TextNode, val value: String)
    val regionalRangesByText = IdentityHashMap<TextNode, List<me.rerere.rikkahub.data.render.RegionalFontRange>>()
    val regionalLeaves = mutableListOf<RegionalTextLeaf>()
    var regionalLanguage: String? = null
    fun flushRegionalText() {
        if (regionalLeaves.isEmpty()) return
        val source = regionalLeaves.joinToString("") { it.value }
        val ranges = regionalFontRanges(source, appLanguageTag, regionalFonts, regionalLanguage)
        var offset = 0
        regionalLeaves.forEach { leaf ->
            val end = offset + leaf.value.length
            regionalRangesByText[leaf.node] = ranges.mapNotNull { range ->
                val start = maxOf(offset, range.start)
                val clippedEnd = minOf(end, range.end)
                if (start >= clippedEnd) null else me.rerere.rikkahub.data.render.RegionalFontRange(
                    start - offset, clippedEnd - offset, range.fontId,
                )
            }
            offset = end
        }
        regionalLeaves.clear()
        regionalLanguage = null
    }
    val regionalBlockedTags = setOf("a", "code", "pre", "samp", "kbd", "ruby", "rt", "svg", "script", "style")
    val regionalBlockTags = setOf("p", "div", "li", "td", "th", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6")
    fun collectRegionalText(node: Node, inheritedLanguage: String? = null) {
        if (node is TextNode) {
            val language = inheritedLanguage
            if (regionalLeaves.isNotEmpty() && regionalLanguage != language) flushRegionalText()
            regionalLanguage = language
            regionalLeaves += RegionalTextLeaf(node, node.wholeText)
            return
        }
        if (node !is Element || node.normalName() in regionalBlockedTags || node.hasClass("ipa") ||
            node.hasClass("prose-math") || node.hasAttr("data-font")
        ) return
        val ownLanguage = node.attr("lang").takeIf { Regex("[A-Za-z0-9-]{1,48}").matches(it) }
        val language = ownLanguage ?: inheritedLanguage
        val isBlock = node.normalName() in regionalBlockTags
        if (isBlock) flushRegionalText()
        node.childNodes().forEach { collectRegionalText(it, language) }
        if (isBlock || ownLanguage != null) flushRegionalText()
    }
    nodes.forEach { collectRegionalText(it) }
    flushRegionalText()
    var count = 0
    fun append(node: Node, parent: Element, depth: Int) {
        if (++count > 4096 || depth > 32) { parent.appendText("[内容过长，请拆分段落]"); return }
        if (node is TextNode) {
            val value = node.wholeText
            val fontable = parent.closest("code,kbd,ruby,rt,a,.ipa,.prose-math,[data-font]") == null
            val fontRanges = if (!fontable) emptyList() else regionalRangesByText[node]
                ?: regionalFontRanges(value, appLanguageTag, regionalFonts, parent.closest("[lang]")?.attr("lang"))
            if ((!decorations.hexSwatches && !decorations.quotedText && fontRanges.isEmpty()) || !fontable) {
                parent.appendText(value); return
            }
            val plan = analyzeChatInline(androidx.compose.ui.text.AnnotatedString(value), decorations)
            val marks = plan.quotes.flatMap { listOf(it.start, it.end) } +
                plan.hexSwatches.flatMap { listOf(it.start, it.end) } +
                fontRanges.flatMap { listOf(it.start, it.end) }
            var cursor = 0
            (marks + value.length).distinct().sorted().forEach { end ->
                if (end <= cursor) return@forEach
                val literal = value.substring(cursor, end)
                var target = if (plan.quotes.any { cursor >= it.start && end <= it.end }) parent.appendElement("span").addClass("quote-accent") else parent
                fontRanges.firstOrNull { cursor >= it.start && end <= it.end }?.let { range ->
                    target = target.appendElement("span").addClass("rikka-local-font-${range.fontId}")
                }
                val swatch = plan.hexSwatches.firstOrNull { it.start == cursor && it.end == end }
                if (swatch != null) target.appendElement("span").addClass("hex-swatch").attr("aria-hidden", "true")
                    .attr("style", "background:$literal")
                target.appendText(literal)
                cursor = end
            }
            return
        }
        if (node !is Element) return
        academicSource(node)?.let { source ->
            Jsoup.parseBodyFragment(source).body().childNodes().forEach { append(it, parent, depth + 1) }
            return
        }
        val tag = node.normalName()
        val lang = node.attr("lang").takeIf { Regex("[A-Za-z0-9-]{1,48}").matches(it) }
        fun children(target: Element) { node.childNodes().forEach { append(it, target, depth + 1) } }
        fun literal() { parent.appendElement("code").addClass("academic-source").text(node.outerHtml()) }
        fun noteDetails(): Element = parent.appendElement("details").addClass("apparatus").also { details ->
            val source = node.outerHtml()
            if (source.length <= MAX_PROSE_FRAGMENT) details.attr("data-rikka-note-source",
                Base64.getEncoder().encodeToString(source.toByteArray(Charsets.UTF_8)))
        }
        when {
            tag == "ipa" || tag == "span" && node.hasClass("ipa") -> {
                if (!settings.ipa) {
                    val source = runCatching { String(Base64.getDecoder().decode(node.attr("data-ipa-source")), Charsets.UTF_8) }
                        .getOrNull()?.takeIf { it.isNotEmpty() && it.length <= MAX_PROSE_FRAGMENT }
                    if (source == null) literal() else parent.appendElement("code").addClass("academic-source").text(source)
                    return
                }
                parent.appendElement("span").addClass("ipa").attr("lang", lang ?: "und-fonipa")
                    .text("/" + node.text().trim().trim('/', '[', ']') + "/")
            }
            tag == "ruby" -> {
                if (!settings.ruby) { literal(); return }
                val ruby = parent.appendElement("ruby")
                val position = node.attr("data-position").ifBlank { node.attr("ruby-position") }
                ruby.addClass(when (position) { "under" -> "ruby-under"; "inter-character" -> "ruby-inter"; else -> "ruby-over" })
                if (lang != null) ruby.attr("lang", lang)
                children(ruby)
            }
            tag in setOf("rt", "rp", "rb") -> children(parent.appendElement(tag))
            tag == "vertical" || tag == "div" && (node.hasClass("vertical-rl") || node.hasClass("vertical-lr") || node.attr("style").contains("vertical-")) -> {
                if (!settings.literary) { literal(); return }
                val wrap = parent.appendElement("div").addClass("vertical-scroll")
                val vertical = wrap.appendElement("div").addClass(if (node.hasClass("vertical-lr") || node.attr("writing-mode") == "vertical-lr") "vertical-lr" else "vertical-rl")
                vertical.attr("lang", lang ?: "ja")
                children(vertical)
            }
            tag == "app" -> {
                if (!settings.literary) { literal(); return }
                val details = noteDetails()
                val lemma = node.children().firstOrNull { it.normalName() == "lem" }
                val summary = details.appendElement("summary")
                if (lemma == null) summary.appendText("校勘注") else append(lemma, summary, depth + 1)
                summary.appendElement("sup").text("〔校〕")
                node.children().filter { it !== lemma }.forEach { child ->
                    val line = details.appendElement("div").addClass("reading")
                    val witness = child.attr("wit").trim().takeTextClusters(240)
                    if (witness.isNotBlank()) line.appendElement("b").text(witness.replace("#", "") + "：")
                    append(child, line, depth + 1)
                }
            }
            tag == "choice" -> {
                if (!settings.literary) { literal(); return }
                val details = noteDetails()
                val preferred = node.children().firstOrNull { it.normalName() in setOf("corr", "reg", "expan") }
                    ?: node.children().firstOrNull()
                val summary = details.appendElement("summary")
                preferred?.let { append(it, summary, depth + 1) }
                summary.appendElement("sup").text("〔异〕")
                node.children().forEach { child ->
                    val line = details.appendElement("div"); line.appendElement("b").text(child.normalName() + "：")
                    append(child, line, depth + 1)
                }
            }
            tag == "note" -> {
                if (!settings.literary) { literal(); return }
                val details = noteDetails()
                details.appendElement("summary").text("〔" + node.attr("n").takeTextClusters(40).ifBlank { "注" } + "〕")
                children(details.appendElement("div"))
            }
            tag == "syntax-tree" -> {
                if (!settings.syntaxTree) { literal(); return }
                val data = runCatching { me.rerere.rikkahub.data.render.compileLinguisticSpec("syntax_tree", node.wholeText()) }.getOrNull()
                if (data == null) parent.appendText("[句法树格式不正确] " + node.text())
                else parent.appendElement("div").addClass("syntax-tree").attr("data-spec", data.toString())
            }
            tag == "span" && node.hasClass("math") -> {
                if (!math) {
                    val source = academicMathSource(node) ?: node.wholeText()
                    parent.appendElement("code").addClass("academic-source").text(source)
                    return
                }
                parent.appendElement("span").addClass(if (node.attr("inline") == "true") "prose-math" else "prose-math display-math")
                    .also { span -> academicMathSource(node)?.let { span.attr("data-math-source", node.attr("data-math-source")) } }
                    .text(node.wholeText().trim().removeSurrounding("$$").removeSurrounding("$"))
            }
            tag == "span" && node.hasAttr("data-font") -> {
                val font = localFontForElement(node)
                if (font == null) children(parent)
                else children(parent.appendElement("span").attr("data-font", font.id).addClass("rikka-local-font-" + font.id).also {
                    val language = font.shapingLocale.ifEmpty { node.localFontLanguage().orEmpty() }
                    if (language.isNotEmpty()) it.attr("lang", language)
                })
            }
            tag == "span" && node.hasClass("user-del") -> children(parent.appendElement("s"))
            tag == "a" -> {
                val citations = markdownCitations(node.text(), node.attr("href"))
                if (citations.isNotEmpty()) {
                    citations.forEach { citation -> parent.appendElement("a").attr("href", "rikka-citation:" + citation.id)
                        .appendElement("sup").text("[${citation.label}]") }
                    return
                }
                val href = node.attr("href").takeIf { candidateValue(it) != null } ?: webLinkUrl(node.attr("href"))
                if (href == null) children(parent) else children(parent.appendElement("a").attr("href", href))
            }
            tag in setOf("lb", "gap", "supplied", "unclear", "tcy") && !settings.literary -> literal()
            tag == "lb" -> parent.appendElement("br")
            tag == "gap" -> parent.appendElement("span").text("〔缺文" + node.attr("extent").takeTextClusters(24) + "〕")
            tag == "supplied" -> { parent.appendText("〔"); children(parent); parent.appendText("〕") }
            tag == "unclear" -> children(parent.appendElement("span").addClass("unclear"))
            tag == "tcy" -> children(parent.appendElement("span").addClass("tcy"))
            // HTML's <p> cannot contain <details>; a prose div preserves inline
            // apparatus instead of the browser silently splitting the sentence.
            tag == "p" -> children(parent.appendElement("div").addClass("prose-paragraph"))
            tag in setOf("div", "span", "strong", "b", "em", "i", "s", "del", "sub", "sup", "br", "code", "samp", "kbd", "u", "mark") -> children(parent.appendElement(tag))
            tag in setOf("lem", "rdg", "sic", "corr", "orig", "reg", "abbr", "expan") -> children(parent)
            else -> literal()
        }
    }
    nodes.forEach { append(it, output, 0) }
    protectLocalFontClusters(output)
    return output.html()
}

/** Cross-element clusters (e.g. <span>e</span> + acute) must not change
 * typeface halfway through. Removing only the font directive preserves text,
 * links, emphasis and the original message stored outside this display DOM. */
private fun protectLocalFontClusters(root: Element) {
    if (root.select("[data-font]").isEmpty()) return
    val projection = StringBuilder()
    val ranges = mutableListOf<Triple<Element, Int, Int>>()
    fun walk(node: Node) {
        if (node is TextNode) { projection.append(node.wholeText); return }
        if (node !is Element) return
        if (node != root && (node.normalName() in setOf("code", "pre", "samp", "kbd", "ruby", "rt", "svg") ||
                node.hasClass("ipa") || node.hasClass("prose-math"))) { projection.append('\uFFFC'); return }
        val block = node != root && node.isBlock
        if (block || node.normalName() == "br") projection.append('\n')
        val start = projection.length
        node.childNodes().forEach(::walk)
        if (node.hasAttr("data-font")) ranges += Triple(node, start, projection.length)
        if (block) projection.append('\n')
    }
    walk(root)
    val boundaries = projection.toString().textClusterRanges().flatMap { listOf(it.first, it.last + 1) }.toHashSet()
    for ((node, start, end) in ranges) if (start !in boundaries || end !in boundaries) {
        node.removeClass("rikka-local-font-" + node.attr("data-font")); node.removeAttr("data-font")
    }
}
