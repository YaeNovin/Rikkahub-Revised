package me.rerere.rikkahub.ui.components.richtext

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

/** Controls parsing only. The source stored in UIMessage and sent to providers is never changed. */
enum class MarkdownRenderMode {
    STANDARD,
    USER_MESSAGE,
}

internal fun preprocessMarkdownContent(
    content: String,
    renderMode: MarkdownRenderMode,
): String {
    val candidateProtected = if (renderMode == MarkdownRenderMode.STANDARD) protectCandidateBlocks(content) else content
    val regionalFontProse = if (renderMode == MarkdownRenderMode.STANDARD) unwrapLocalFontOnlyFences(candidateProtected) else candidateProtected
    val inlineProse = promoteAcademicInlineCode(regionalFontProse)
    val rawSvgProtected = normalizeTypographyBlocks(protectRawSvg(protectAcademicProse(protectProseLiteralHtml(inlineProse))))
    val sourceProtected = if (renderMode == MarkdownRenderMode.USER_MESSAGE) {
        preserveUserMessageSource(rawSvgProtected)
    } else {
        rawSvgProtected
    }
    val safeSource = if (renderMode == MarkdownRenderMode.USER_MESSAGE) sourceProtected else protectRawHtml(sourceProtected)
    return decorateInlineIpa(normalizeMarkdownCitations(normalizeMarkdownProseLinks(prepareProseMath(safeSource))))
}

/**
 * Preserve tag-shaped source without guessing code from words, punctuation or indentation.
 * Code panels in user Markdown require an explicit code fence.
 */
internal fun preserveUserMessageSource(content: String): String {
    if (content.isEmpty()) return content
    return protectUnsupportedHtmlTags(content.replace("\r\n", "\n").replace('\r', '\n'))
}

private val userSourceParser = ThreadLocal.withInitial { MarkdownParser(GFMFlavourDescriptor()) }

internal val SUPPORTED_HTML_TAGS = setOf(
    "a", "abbr", "article", "aside", "b", "bdi", "bdo", "blockquote", "br", "caption",
    "cite", "code", "col", "colgroup", "dd", "del", "details", "div", "dl", "dt", "em",
    "fieldset", "figcaption", "figure", "font", "footer", "h1", "h2", "h3", "h4", "h5",
    "h6", "header", "hr", "i", "img", "input", "kbd", "label", "legend", "li", "main",
    "mark", "nav", "ol", "p", "pre", "progress", "q", "s", "samp", "section", "small", "span",
    "strike", "strong", "sub", "summary", "sup", "svg", "table", "tbody", "td", "tfoot",
    "th", "thead", "time", "tr", "u", "ul", "var", "wbr",
)
private val BALANCED_INLINE_HTML_TAGS = setOf(
    "a", "abbr", "b", "bdi", "bdo", "cite", "code", "del", "em", "font", "i", "kbd",
    "mark", "q", "s", "small", "span", "strike", "strong", "sub", "sup", "time", "u", "var",
)
private val VOID_HTML_TAGS = setOf("br", "hr", "img", "input")
private val HTML_TAG_NAME_REGEX = Regex("^</?\\s*([A-Za-z][A-Za-z0-9:-]*)")

private data class HtmlToken(
    val start: Int,
    val endExclusive: Int,
    val name: String,
    val closing: Boolean,
    val selfClosing: Boolean,
)

private fun protectUnsupportedHtmlTags(content: String): String {
    if ('<' !in content) return content
    val tokens = collectHtmlTokens(content)
    if (tokens.isEmpty()) return content

    val matched = BooleanArray(tokens.size)
    val openings = mutableMapOf<String, ArrayDeque<Int>>()
    tokens.forEachIndexed { tokenIndex, token ->
        if (token.name !in BALANCED_INLINE_HTML_TAGS || token.selfClosing) return@forEachIndexed
        if (!token.closing) {
            openings.getOrPut(token.name) { ArrayDeque() }.addLast(tokenIndex)
        } else {
            val opening = openings[token.name]?.removeLastOrNull() ?: return@forEachIndexed
            matched[opening] = true
            matched[tokenIndex] = true
        }
    }

    val output = StringBuilder(content.length + 32)
    var cursor = 0
    tokens.forEachIndexed { tokenIndex, token ->
        output.append(content, cursor, token.start)
        val tokenText = content.substring(token.start, token.endExclusive)
        val supported = token.name in SUPPORTED_HTML_TAGS || isMarkdownAutolink(tokenText)
        val balanced = token.name !in BALANCED_INLINE_HTML_TAGS || token.selfClosing || matched[tokenIndex]
        if (supported && balanced) {
            output.append(content, token.start, token.endExclusive)
        } else {
            output.append(
                content.substring(token.start, token.endExclusive)
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;"),
            )
        }
        cursor = token.endExclusive
    }
    output.append(content, cursor, content.length)
    return output.toString()
}

private val MARKDOWN_AUTOLINK_REGEX = Regex(
    "^<(?:(?:https?|ftp)://|mailto:|[^\\s<>@]+@)[^<>]+>$",
    RegexOption.IGNORE_CASE,
)

private fun isMarkdownAutolink(token: String): Boolean = MARKDOWN_AUTOLINK_REGEX.matches(token)

private fun collectHtmlTokens(content: String): List<HtmlToken> {
    val tokens = mutableListOf<HtmlToken>()
    val literalRanges = mutableListOf<IntRange>()
    fun collect(node: ASTNode) {
        if (node.type == MarkdownElementTypes.CODE_FENCE || node.type == MarkdownElementTypes.CODE_BLOCK ||
            node.type == MarkdownElementTypes.CODE_SPAN) {
            literalRanges += node.startOffset until node.endOffset
        } else node.children.forEach(::collect)
    }
    collect(checkNotNull(userSourceParser.get()).buildMarkdownTreeFromString(content))
    var index = 0
    var rangeIndex = 0
    while (index < content.length) {
        while (rangeIndex < literalRanges.size && literalRanges[rangeIndex].last < index) rangeIndex++
        val literal = literalRanges.getOrNull(rangeIndex)
        if (literal != null && index in literal) {
            index = literal.last + 1
            continue
        }
        if (content[index] != '<') {
            index++
            continue
        }
        // A pasted processing instruction is source text, not an invisible HTML node.
        if (content.startsWith("<?", index)) {
            tokens += HtmlToken(index, index + 2, "?source", closing = false, selfClosing = true)
            index += 2
            continue
        }
        if (content.startsWith("<!--", index)) {
            val end = content.indexOf("-->", index + 4)
            index = if (end >= 0) end + 3 else content.length
            continue
        }
        val end = htmlTokenEnd(content, index) ?: run {
            index++
            continue
        }
        val tokenText = content.substring(index, end)
        val name = HTML_TAG_NAME_REGEX.find(tokenText)?.groupValues?.get(1)?.lowercase()
        if (name != null) {
            tokens += HtmlToken(
                start = index,
                endExclusive = end,
                name = name,
                closing = tokenText.startsWith("</"),
                selfClosing = name in VOID_HTML_TAGS || tokenText.trimEnd().endsWith("/>"),
            )
        }
        index = end
    }
    return tokens
}

private fun htmlTokenEnd(content: String, start: Int): Int? {
    var quote: Char? = null
    for (index in start + 1 until content.length) {
        val char = content[index]
        if (quote != null) {
            if (char == quote) quote = null
        } else if (char == '\'' || char == '"') {
            quote = char
        } else if (char == '>') {
            return index + 1
        } else if (char == '\n' || char == '\r') {
            return null
        }
    }
    return null
}
