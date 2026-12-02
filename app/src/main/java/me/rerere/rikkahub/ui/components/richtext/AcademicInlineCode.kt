package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.utils.escapeHtml
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

private val inlineAcademicParser = ThreadLocal.withInitial { MarkdownParser(GFMFlavourDescriptor()) }
private val literalAcademicHtmlOpening = Regex(
    """<\s*(code|pre|samp|kbd|script|style)(?:\s[^>]*)?>""",
    RegexOption.IGNORE_CASE,
)
private val opaqueAcademicCodeNodes = setOf(
    MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.HTML_BLOCK,
    MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK,
    MarkdownElementTypes.SHORT_REFERENCE_LINK, MarkdownElementTypes.LINK_DEFINITION,
    MarkdownElementTypes.IMAGE, MarkdownElementTypes.AUTOLINK,
)

/**
 * Explicit prose notation still renders when a model wraps it in Markdown inline code.
 * Only generated, allowlisted academic fragments leave the literal-code path. All surrounding
 * text keeps code semantics; fences, HTML literal regions and link destinations stay opaque.
 */
internal fun promoteAcademicInlineCode(content: String): String {
    if ('`' !in content || content.none { it == '<' || it == '$' || it == '\\' || it == '/' }) return content
    val literalRanges = mutableListOf<IntRange>()
    val codeSpans = mutableListOf<ASTNode>()
    fun collect(node: ASTNode) {
        if (node.type in opaqueAcademicCodeNodes) return
        if (node.type == MarkdownElementTypes.CODE_SPAN) {
            codeSpans += node
            return
        }
        if (node.type == MarkdownTokenTypes.HTML_TAG) {
            val tag = literalAcademicHtmlOpening.matchEntire(content.substring(node.startOffset, node.endOffset))
                ?.groupValues?.get(1)
            if (tag != null) {
                val close = Regex("""</$tag\s*>""", RegexOption.IGNORE_CASE).find(content, node.endOffset)
                literalRanges += node.startOffset until (close?.range?.last?.plus(1) ?: content.length)
            }
        }
        node.children.forEach(::collect)
    }
    collect(checkNotNull(inlineAcademicParser.get()).buildMarkdownTreeFromString(content))
    val edits = mutableListOf<Pair<IntRange, String>>()
    fun promote(node: ASTNode) {
        if (literalRanges.any { node.startOffset in it }) return
        val source = content.substring(node.startOffset, node.endOffset)
        val code = markdownCodeSpanText(source)
        if (code.length > MAX_PROSE_FRAGMENT) return
        val prepared = decorateInlineIpa(prepareProseMath(protectAcademicProse(code), protectRejectedDollars = false))
        if (prepared == code) return
        val fragments = academicSourcePattern.findAll(prepared).toList()
        if (fragments.isEmpty()) return
        val replacement = StringBuilder()
        var cursor = 0
        fun appendLiteral(end: Int): Boolean {
            if (cursor == end) return true
            val literal = "<code>${prepared.substring(cursor, end).escapeHtml()}</code>"
            if (literal.length > MAX_PROSE_FRAGMENT) return false
            replacement.append(academicSourceMarker(literal, false))
            return true
        }
        for (fragment in fragments) {
            if (!appendLiteral(fragment.range.first)) return
            replacement.append(fragment.value)
            cursor = fragment.range.last + 1
        }
        if (!appendLiteral(prepared.length)) return
        edits += (node.startOffset until node.endOffset) to replacement.toString()
    }
    codeSpans.forEach(::promote)
    if (edits.isEmpty()) return content
    return StringBuilder(content).apply {
        edits.asReversed().forEach { (range, replacement) -> replace(range.first, range.last + 1, replacement) }
    }.toString()
}
