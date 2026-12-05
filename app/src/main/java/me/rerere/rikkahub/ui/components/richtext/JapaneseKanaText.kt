package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.TextUnit
import me.rerere.rikkahub.utils.textClusterRanges
import java.text.Normalizer

internal data class JapaneseKanaGlyph(val start: Int, val end: Int, val display: String) {
    val key get() = "rikka-klee-kana-$start-$end"
}

/** Android can select a system face before shaping Klee's decomposed kana,
 * because this particular original lacks U+3099. Display its verified NFC
 * glyph through an inline canvas, keeping the parent's exact source/offsets.
 * This is limited to the 58 canonical kana pairs audited against that font. */
internal fun japaneseKanaGlyphs(text: AnnotatedString): List<JapaneseKanaGlyph> {
    val spans = text.getStringAnnotations(RESOLVED_LOCAL_FONT_TAG, 0, text.length)
    if (spans.none { it.item == "klee-one" } || text.text.none { it == '\u3099' || it == '\u309a' }) return emptyList()
    val protected = text.getStringAnnotations(0, text.length).filter {
        it.tag == CHAT_LITERAL_TAG || it.tag == "androidx.compose.foundation.text.inlineContent"
    }
    return text.text.textClusterRanges().mapNotNull { cluster ->
        val start = cluster.first; val end = cluster.last + 1
        if (end - start != 2 || spans.lastOrNull { it.start <= start && it.end >= end }?.item != "klee-one" ||
            protected.any { it.start < end && it.end > start } ||
            text.spanStyles.none { it.start <= start && it.end >= end && it.item.fontFamily != null }) return@mapNotNull null
        val base = text[start].code; val mark = text[start + 1]
        if (!(base in 0x3041..0x3096 || base in 0x30a1..0x30fa || base == 0x309d || base == 0x30fd) ||
            mark != '\u3099' && mark != '\u309a') return@mapNotNull null
        val glyph = Normalizer.normalize(text.text.substring(start, end), Normalizer.Form.NFC)
        glyph.takeIf { it.length == 1 }?.let { JapaneseKanaGlyph(start, end, it) }
    }
}

internal fun AnnotatedString.withJapaneseKanaAnnotations(glyphs: List<JapaneseKanaGlyph>): AnnotatedString =
    AnnotatedString.Builder(this).apply {
        glyphs.forEach { addStringAnnotation("androidx.compose.foundation.text.inlineContent", it.key, it.start, it.end) }
    }.toAnnotatedString()

@Composable
internal fun rememberJapaneseKanaContent(
    text: AnnotatedString, existing: Map<String, InlineTextContent>, style: TextStyle,
): DecoratedChatText {
    val glyphs = remember(text, existing) { japaneseKanaGlyphs(text).filterNot { it.key in existing } }
    if (glyphs.isEmpty()) return DecoratedChatText(text, existing)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val labels = remember(text, glyphs, style) { glyphs.map { glyph ->
        var resolved = style.toSpanStyle()
        text.spanStyles.filter { it.start <= glyph.start && it.end >= glyph.end }.forEach { resolved = resolved.merge(it.item) }
        text.getLinkAnnotations(glyph.start, glyph.end).forEach { link ->
            val linkStyle = when (val annotation = link.item) {
                is LinkAnnotation.Url -> annotation.styles?.style
                is LinkAnnotation.Clickable -> annotation.styles?.style
                else -> null
            }
            if (linkStyle != null) resolved = resolved.merge(linkStyle)
        }
        AnnotatedString(glyph.display, spanStyle = resolved)
    } }
    val layouts = labels.map { measurer.measure(it, style.copy(lineHeight = TextUnit.Unspecified), softWrap = false, maxLines = 1) }
    return remember(text, glyphs, existing, style, layouts, density) {
        val additions = glyphs.mapIndexed { index, glyph ->
            val layout = layouts[index]
            glyph.key to InlineTextContent(Placeholder(with(density) { layout.size.width.coerceAtLeast(1).toSp() },
                with(density) { layout.size.height.coerceAtLeast(1).toSp() }, PlaceholderVerticalAlign.TextBottom)) {
                // No independently selectable child: the outer text still
                // carries the original two-character alternate text.
                Canvas(Modifier.fillMaxSize()) { drawText(layout) }
            }
        }.toMap()
        DecoratedChatText(text.withJapaneseKanaAnnotations(glyphs), existing + additions)
    }
}
