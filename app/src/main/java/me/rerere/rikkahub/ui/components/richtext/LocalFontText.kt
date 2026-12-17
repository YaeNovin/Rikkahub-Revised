package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import me.rerere.rikkahub.data.render.LocalFontStyle
import me.rerere.rikkahub.data.render.LocalFontRegistry
import me.rerere.rikkahub.data.render.LocalFontStyles
import me.rerere.rikkahub.data.render.RegionalFontPreferences
import me.rerere.rikkahub.data.render.regionalFontRanges
import me.rerere.rikkahub.utils.textClusterRanges
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

internal const val LOCAL_FONT_TAG = "rikkahub.local-font"
internal const val LOCAL_FONT_LANGUAGE_TAG = "rikkahub.local-font-language"
internal const val RESOLVED_LOCAL_FONT_TAG = "rikkahub.resolved-local-font"
private val spanToken = Regex("""<(/?)span\b[^>]*>""", RegexOption.IGNORE_CASE)
internal val localFontOpening = Regex("""<span[ \t]+data-font[ \t]*=[ \t]*(["'])([^"'<>\r\n]{1,64})\1(?:[ \t]+lang[ \t]*=[ \t]*(["'])([A-Za-z0-9-]{1,48})\3)?[ \t]*>""", RegexOption.IGNORE_CASE)
private val fontParagraphBreak = Regex("""\r?\n[ \t]*\r?\n""")

internal fun org.jsoup.nodes.Element.localFontLanguage(): String? =
    closest("[lang]")?.attr("lang")

/** Author formatting is kept, but cannot be used to carry a font directive. */
internal fun localFontForElement(element: org.jsoup.nodes.Element): LocalFontStyle? {
    val font = LocalFontStyles.resolve(element.attr("data-font")) ?: return null
    if (element.parents().any { it.hasAttr("data-font") }) return null
    fun plain(node: org.jsoup.nodes.Node): Boolean = node is org.jsoup.nodes.TextNode ||
        node is org.jsoup.nodes.Element && node.normalName() == "span" && node.classNames() == setOf("quote-accent") && node.childNodes().all(::plain)
    if (!element.childNodes().all(::plain)) return null
    return font.takeIf { me.rerere.rikkahub.data.render.LocalFontContentPolicy.accepts(it, element.wholeText(), element.localFontLanguage()) }
}

/** Admit complete bounded pairs only, without broadening the existing HTML allowlist. */
internal fun localFontTagOffsets(content: String): Set<Int> {
    if (!content.contains("data-font", true)) return emptySet()
    val literals = mutableListOf<IntRange>()
    fun visit(node: ASTNode) {
        if (node.type in setOf(MarkdownElementTypes.CODE_FENCE, MarkdownElementTypes.CODE_BLOCK, MarkdownElementTypes.CODE_SPAN,
                MarkdownElementTypes.IMAGE, MarkdownElementTypes.AUTOLINK, MarkdownElementTypes.LINK_DEFINITION, MarkdownTokenTypes.HTML_TAG) ||
            node.type.toString() in setOf("INLINE_MATH", "BLOCK_MATH", "LINK_DESTINATION")) {
            literals += node.startOffset until node.endOffset
        } else node.children.forEach(::visit)
    }
    visit(MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(content))
    Regex("""<(code|pre|samp|kbd|script|style)\b[^>]*>[\s\S]*?(?:</\1\s*>|$)""", RegexOption.IGNORE_CASE)
        .findAll(content).forEach { literals += it.range }
    val stack = ArrayDeque<MatchResult>()
    val offsets = mutableSetOf<Int>()
    for (token in spanToken.findAll(content)) {
        if (literals.any { token.range.first in it && it.first != token.range.first }) continue
        if (token.groupValues[1].isEmpty()) {
            if (stack.size >= 32) return emptySet()
            stack.addLast(token)
        } else {
            val opening = stack.removeLastOrNull() ?: continue
            if (localFontOpening.matches(opening.value) && token.value.matches(Regex("""</span[ \t]*>""", RegexOption.IGNORE_CASE)) &&
                token.range.last - opening.range.first < MAX_PROSE_FRAGMENT &&
                !fontParagraphBreak.containsMatchIn(content.substring(opening.range.last + 1, token.range.first))) {
                offsets += opening.range.first; offsets += token.range.first
            }
        }
    }
    return offsets
}

/** Some models wrap regional-font prose in an HTML/plain-text fence. Unwrap only
 * a body containing ordinary text, valid font spans, and harmless paragraph
 * breaks. Arbitrary HTML and mixed code samples remain fenced. */
internal fun unwrapLocalFontOnlyFences(content: String): String {
    if (!content.contains("data-font", ignoreCase = true) ||
        !content.contains("```") && !content.contains("~~~")
    ) return content
    val fence = Regex("""(?m)^ {0,3}(`{3,}|~{3,})([^\r\n]*)\r?\n([\s\S]*?)\r?\n {0,3}(`{3,}|~{3,})[ \t]*(?=\r?\n|$)""")
    val edits = mutableListOf<Pair<IntRange, String>>()
    for (match in fence.findAll(content)) {
        val marker = match.groupValues[1]
        val closing = match.groupValues[4]
        if (marker.first() != closing.first() || closing.length < marker.length) continue
        val info = match.groupValues[2].trim().split(Regex("\\s+"), limit = 2).firstOrNull().orEmpty().lowercase()
        if (info !in setOf("", "html", "htm", "plaintext", "text", "txt", "xml")) continue
        val body = match.groupValues[3]
        if (!body.contains("data-font", ignoreCase = true)) continue
        val document = Jsoup.parseBodyFragment(body).apply { outputSettings().prettyPrint(false) }
        val spans = document.select("span[data-font]")
        fun isAllowedProse(node: Node): Boolean = when (node) {
            is TextNode -> true
            is Element -> when {
                node.normalName() == "span" && node.hasAttr("data-font") ->
                    node.attributes().asList().all { it.key in setOf("data-font", "lang") } &&
                        node.childNodes().all { it is TextNode } && localFontForElement(node) != null
                node.normalName() == "p" -> node.attributes().size() == 0 && node.childNodes().all(::isAllowedProse)
                node.normalName() == "br" -> node.attributes().size() == 0 && node.childNodes().isEmpty()
                else -> false
            }
            else -> false
        }
        if (spans.isEmpty() || document.body().childNodes().any { !isAllowedProse(it) } ||
            spans.any { element ->
                element.attributes().asList().any { it.key !in setOf("data-font", "lang") } ||
                    localFontForElement(element) == null
            }
        ) continue
        if (localFontTagOffsets(body).size != spans.size * 2) continue
        val prose = buildString {
            document.body().childNodes().forEach { node ->
                if (node is Element && node.normalName() == "p") {
                    node.childNodes().forEach { append(it.outerHtml()) }
                } else append(node.outerHtml())
            }
        }
        edits += match.range to prose.trim()
    }
    if (edits.isEmpty()) return content
    return StringBuilder(content).apply {
        edits.asReversed().forEach { (range, replacement) -> replace(range.first, range.last + 1, replacement) }
    }.toString()
}

/** Annotation offsets refer to displayed text. Literal code and inline objects retain their fonts. */
internal fun AnnotatedString.withLocalFontStyles(caveatFont: FontFamily): AnnotatedString {
    return withLocalFontStyles(mapOf(LocalFontStyle.CAVEAT to caveatFont))
}

internal fun AnnotatedString.withLocalFontStyles(
    fonts: Map<LocalFontStyle, FontFamily>,
    registry: LocalFontRegistry = LocalFontStyles.registry,
): AnnotatedString {
    val spans = getStringAnnotations(LOCAL_FONT_TAG, 0, length)
    if (spans.isEmpty()) return this
    val blocked = getStringAnnotations(0, length).filter {
        it.tag == CHAT_LITERAL_TAG || it.tag == "androidx.compose.foundation.text.inlineContent"
    }.sortedBy { it.start }
    val clusters = text.textClusterRanges()
    val boundaries = clusters.flatMap { listOf(it.first, it.last + 1) }.toHashSet()
    return AnnotatedString.Builder(this).apply {
        spans.sortedWith(compareBy<AnnotatedString.Range<String>> { it.start }.thenByDescending { it.end }).forEach { span ->
            if (span.start !in boundaries || span.end !in boundaries) return@forEach
            val localFont = registry.resolve(span.item) ?: return@forEach
            val family = fonts[localFont] ?: return@forEach
            val language = getStringAnnotations(LOCAL_FONT_LANGUAGE_TAG, span.start, span.end)
                .lastOrNull { it.start <= span.start && it.end >= span.end }?.item
            if (blocked.any { it.start < span.end && it.end > span.start } ||
                spans.any { it !== span && it.start < span.end && it.end > span.start } ||
                !me.rerere.rikkahub.data.render.LocalFontContentPolicy.accepts(localFont, text.substring(span.start, span.end), language)) return@forEach
            fun appendCompleteClusters(start: Int, end: Int) {
                val contained = clusters.filter { it.first >= start && it.last < end }
                if (contained.isNotEmpty()) {
                    val first = contained.first().first; val last = contained.last().last + 1
                    val face = if (localFont.languageScope == "unrestricted") SpanStyle(fontFamily = family)
                    else SpanStyle(fontFamily = family, localeList = LocaleList(localFont.shapingLocale),
                        fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None,
                        fontFeatureSettings = "'locl' 1")
                    addStyle(face, first, last)
                    addStringAnnotation(RESOLVED_LOCAL_FONT_TAG, localFont.id, first, last)
                }
            }
            var cursor = span.start
            for (literal in blocked) {
                if (literal.end <= cursor) continue
                if (literal.start >= span.end) break
                if (literal.start > cursor) appendCompleteClusters(cursor, literal.start)
                cursor = maxOf(cursor, literal.end).coerceAtMost(span.end)
            }
            if (cursor < span.end) appendCompleteClusters(cursor, span.end)
        }
    }.toAnnotatedString()
}

/** Apply user-selected language faces to prose while leaving code, inline objects,
 * and model-controlled local font spans under their existing rendering rules. */
internal fun AnnotatedString.withRegionalFontStyles(
    fonts: Map<LocalFontStyle, FontFamily>,
    appLanguageTag: String,
    preferences: RegionalFontPreferences,
    registry: LocalFontRegistry = LocalFontStyles.registry,
): AnnotatedString {
    if (fonts.isEmpty() || text.isEmpty()) return this
    val blocked = getStringAnnotations(0, length).filter {
        it.tag == CHAT_LITERAL_TAG || it.tag == LOCAL_FONT_TAG ||
            it.tag == "androidx.compose.foundation.text.inlineContent"
    }
    val clusters = text.textClusterRanges()
    val boundaries = clusters.flatMap { listOf(it.first, it.last + 1) }.toHashSet()
    val ranges = regionalFontRanges(text, appLanguageTag, preferences)
    if (ranges.isEmpty()) return this
    return AnnotatedString.Builder(this).apply {
        ranges.forEach { range ->
            if (range.start !in boundaries || range.end !in boundaries ||
                blocked.any { it.start < range.end && it.end > range.start }
            ) return@forEach
            val language = getStringAnnotations(LOCAL_FONT_LANGUAGE_TAG, range.start, range.end)
                .lastOrNull { it.start <= range.start && it.end >= range.end }?.item
            // Explicit non-CJK language tags suppress application-locale guessing.
            if (language != null && !language.startsWith("ja", true) && !language.startsWith("zh", true)) return@forEach
            val font = registry.resolve(range.fontId) ?: return@forEach
            val family = fonts[font] ?: return@forEach
            if (spanStyles.any { it.item.fontFamily != null && it.start < range.end && it.end > range.start }) return@forEach
            addStyle(
                SpanStyle(fontFamily = family, localeList = LocaleList(font.shapingLocale),
                    fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal,
                    fontSynthesis = FontSynthesis.None, fontFeatureSettings = "'locl' 1"),
                range.start,
                range.end,
            )
            addStringAnnotation(RESOLVED_LOCAL_FONT_TAG, font.id, range.start, range.end)
        }
    }.toAnnotatedString()
}
