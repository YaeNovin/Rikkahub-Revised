package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.runtime.staticCompositionLocalOf
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.Base64

internal const val CANDIDATE_SOURCE = "data-rikka-candidate-source"
internal const val CANDIDATE_LINK = "#rk-candidate"
internal const val CANDIDATE_URI = "#rk-candidate="
internal data class CandidateSelection(val value: String, val purpose: String) {
    fun message(): String? = if (validCandidateText(value, 120) && validCandidateText(purpose, 80))
        "已选择「$value」作为$purpose。" else null
}
internal val LocalCandidateSender = staticCompositionLocalOf<((CandidateSelection) -> Boolean)?> { null }
internal val LocalCandidateLinkScope = staticCompositionLocalOf { false }
internal data class CandidateBlock(val title: String, val purpose: String, val markdown: String)
private val preparedCandidates = object : LinkedHashMap<String, String>(32, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 32
}
internal fun cachedCandidateMarkdown(source: String): String? = synchronized(preparedCandidates) { preparedCandidates[source] }

internal fun validCandidateText(text: String, max: Int): Boolean =
    text.isNotBlank() && text == text.trim() && text.length <= max &&
        text.none { it.isISOControl() || it in "\u2028\u2029\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069" }

private val candidateBlockPattern = Regex("\\A {0,3}(<details\\b[^>]*>)\\s*<summary>([^<]*)</summary>([\\s\\S]*)</details>\\s*\\z")
internal fun parseCandidateBlock(source: String): CandidateBlock? {
    if (source.length > 32768) return null
    val match = candidateBlockPattern.matchEntire(source) ?: return null
    val header = Jsoup.parseBodyFragment(match.groupValues[1]).selectFirst("details") ?: return null
    if (header.attributes().asList().map { it.key }.toSet() != setOf("data-rikka-candidates", "data-purpose") ||
        header.attr("data-rikka-candidates") != "1") return null
    val purpose = header.attr("data-purpose")
    val title = org.jsoup.parser.Parser.unescapeEntities(match.groupValues[2], false).trim()
    val body = match.groupValues[3].trim()
    if (!validCandidateText(purpose, 80) || !validCandidateText(title, 120) || body.isBlank() ||
        Regex("</?details\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)) return null
    return CandidateBlock(title, purpose, body)
}

/** Only complete, dedicated top-level HTML blocks become native candidates.
 * Code fences, inline examples, ordinary details and incomplete streams stay untouched. */
internal fun protectCandidateBlocks(content: String): String {
    if (!content.contains("data-rikka-candidates")) return content
    val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(content)
    val replacements = mutableListOf<Pair<IntRange, String>>()
    val htmlStarts = mutableListOf<Int>()
    val codeRanges = mutableListOf<IntRange>()
    fun visit(node: ASTNode) {
        if (node.type in setOf(MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.CODE_SPAN)) {
            codeRanges += node.startOffset until node.endOffset
            return
        }
        if (node.type == MarkdownElementTypes.HTML_BLOCK) {
            htmlStarts += node.startOffset
        } else node.children.forEach(::visit)
    }
    visit(tree)
    // CommonMark HTML blocks end at a blank line; the dedicated wrapper spans
    // those boundaries so its body can contain real GFM paragraphs and tables.
    val closings = Regex("(?m)^ {0,3}</details>[ \\t]*(?:\\r?\\n|$)")
    var consumed = -1
    htmlStarts.forEach { start ->
        if (start <= consumed || !content.substring(start, minOf(start + 9, content.length)).trimStart().startsWith("<details")) return@forEach
        val close = closings.findAll(content, start).firstOrNull { match -> codeRanges.none { match.range.first in it } } ?: return@forEach
        val raw = content.substring(start, close.range.last + 1)
        if (parseCandidateBlock(raw) != null) {
            val encoded = Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))
            replacements += (start..close.range.last) to "<div $CANDIDATE_SOURCE=\"$encoded\"></div>\n"
            consumed = close.range.last
        }
    }
    return StringBuilder(content).apply {
        replacements.asReversed().forEach { (range, replacement) -> replace(range.first, range.last + 1, replacement) }
    }.toString()
}

internal fun candidateBlock(element: Element): CandidateBlock? = runCatching {
    val encoded = element.attr(CANDIDATE_SOURCE)
    // UTF-8/base64 expansion is larger for Chinese text than for ASCII.
    if (encoded.length > 180000) return null
    parseCandidateBlock(String(Base64.getDecoder().decode(encoded), Charsets.UTF_8))
}.getOrNull()

internal fun candidateUri(text: String): String? = text.takeIf { validCandidateText(it, 120) }?.let {
    CANDIDATE_URI + Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8))
}
internal fun candidateValue(uri: String): String? = runCatching {
    if (!uri.startsWith(CANDIDATE_URI) || uri.length > 700) return null
    String(Base64.getUrlDecoder().decode(uri.removePrefix(CANDIDATE_URI)), Charsets.UTF_8).takeIf { validCandidateText(it, 120) }
}.getOrNull()

/** Rewrite only candidate destinations within an already validated group.
 * Ordinary Markdown links elsewhere retain their original destinations. */
internal fun prepareCandidateMarkdown(source: String): String {
    cachedCandidateMarkdown(source)?.let { return it }
    val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(source)
    val replacements = mutableListOf<Pair<IntRange, String>>()
    fun visit(node: ASTNode) {
        if (node.type in setOf(MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.CODE_SPAN)) return
        if (node.type == MarkdownElementTypes.INLINE_LINK && markdownLinkDestination(node, source) == CANDIDATE_LINK && replacements.size < 32) {
            val destination = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION } ?: return
            // Read the literal GFM label before IPA/math decoration can replace
            // its glyphs with measured inline placeholders.
            val literal = source.substring(node.startOffset, node.endOffset)
            val flavour = GFMFlavourDescriptor(makeHttpsAutoLinks = true, useSafeLinks = true)
            val html = org.intellij.markdown.html.HtmlGenerator(literal, MarkdownParser(flavour).buildMarkdownTreeFromString(literal), flavour).generateHtml()
            val label = Jsoup.parseBodyFragment(html).selectFirst("a")?.text() ?: return
            val uri = candidateUri(label) ?: return
            replacements += (destination.startOffset until destination.endOffset) to uri
        } else node.children.forEach(::visit)
    }
    visit(tree)
    val prepared = StringBuilder(source).apply {
        replacements.asReversed().forEach { (range, replacement) -> replace(range.first, range.last + 1, replacement) }
    }.toString()
    synchronized(preparedCandidates) {
        preparedCandidates[source] = prepared
        while (preparedCandidates.entries.sumOf { it.key.length + it.value.length } > 256 * 1024) {
            preparedCandidates.remove(preparedCandidates.keys.first())
        }
    }
    return prepared
}
