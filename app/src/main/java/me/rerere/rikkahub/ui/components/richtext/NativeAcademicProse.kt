package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/** Ordinary annotated prose does not need a browser, its admission budget or a page load. */
internal fun nativeAcademicMarkup(markup: String): Element? {
    val body = Jsoup.parseBodyFragment(markup).body()
    if (body.select(".vertical-scroll,.apparatus,.syntax-tree,.unclear,ruby.ruby-inter,ruby.ruby-under").isNotEmpty()) return null
    if (body.select(".prose-math").any { it.wholeText().contains("\\ce{") || it.wholeText().contains("\\pu{") }) return null
    return body
}

internal sealed interface NativeAcademicRun {
    data class Text(val nodes: List<Node>) : NativeAcademicRun
    data class Formula(val source: String) : NativeAcademicRun
}

/** Keep display equations separate without promoting their neighbouring prose to a math block. */
internal fun nativeAcademicRuns(nodes: List<Node>): List<NativeAcademicRun> {
    val runs = mutableListOf<NativeAcademicRun>()
    fun append(run: NativeAcademicRun) {
        val previous = runs.lastOrNull()
        if (previous is NativeAcademicRun.Text && run is NativeAcademicRun.Text)
            runs[runs.lastIndex] = NativeAcademicRun.Text(previous.nodes + run.nodes)
        else runs += run
    }
    for (node in nodes) when {
        node is Element && node.hasClass("display-math") -> append(NativeAcademicRun.Formula(node.wholeText()))
        node is Element && node.select(".display-math").isNotEmpty() -> nativeAcademicRuns(node.childNodes()).forEach { run ->
            append(if (run is NativeAcademicRun.Text) NativeAcademicRun.Text(listOf(node.clone().empty().also { wrapper ->
                run.nodes.forEach { wrapper.appendChild(it.clone()) }
            })) else run)
        }
        else -> append(NativeAcademicRun.Text(listOf(node)))
    }
    return runs
}

internal val LocalNativeAcademicContext = staticCompositionLocalOf<NativeAcademicContext?> { null }

internal class NativeAcademicContext(val measurer: TextMeasurer, val maximumWidth: Int) {
    fun appendIpa(
        builder: AnnotatedString.Builder, element: Element, contents: MutableMap<String, InlineTextContent>,
        density: Density, style: TextStyle,
    ) {
        val source = element.wholeText()
        val layout = measurer.measure(source, style.copy(fontFamily = FontFamily.Serif,
            lineHeight = TextUnit.Unspecified), constraints = Constraints(maxWidth = maximumWidth.coerceAtLeast(1)))
        val key = "ipa-${contents.size}"
        builder.withChatLiteral { appendInlineContent(key, source) }
        contents[key] = InlineTextContent(Placeholder(with(density) { layout.size.width.coerceAtLeast(1).toSp() },
            with(density) { layout.size.height.coerceAtLeast(1).toSp() }, PlaceholderVerticalAlign.TextBottom)) {
            val color = style.color.takeUnless { it == androidx.compose.ui.graphics.Color.Unspecified } ?: LocalContentColor.current
            Canvas(Modifier.fillMaxSize()) { drawText(layout, color = color) }
        }
    }

    fun appendRuby(
        builder: AnnotatedString.Builder, element: Element, contents: MutableMap<String, InlineTextContent>,
        density: Density, style: TextStyle,
    ) {
        val copy = element.clone()
        val reading = copy.select("rt").joinToString(" ") { it.wholeText() }
        copy.select("rt,rp").remove()
        val base = copy.wholeText()
        if (base.isEmpty() || reading.isEmpty()) { builder.append(base); return }
        val font = style.fontSize.takeIf { it.isSpecified && it.type == TextUnitType.Sp } ?: 16.sp
        val baseStyle = style.copy(fontSize = font, lineHeight = TextUnit.Unspecified)
        val readingStyle = baseStyle.copy(fontSize = font * .55f, fontFamily = FontFamily.Default)
        val constraints = Constraints(maxWidth = maximumWidth.coerceAtLeast(1))
        val main = measurer.measure(base, baseStyle, overflow = TextOverflow.Visible, constraints = constraints)
        val annotation = measurer.measure(reading, readingStyle, overflow = TextOverflow.Visible, constraints = constraints)
        val width = maxOf(main.size.width, annotation.size.width, 1)
        // Reserve real annotation height plus breathing room; rt must not consume
        // the preceding line's leading, even with a compact user line-height.
        val topGap = with(density) { (font * .12f).toPx() }
        val readingGap = with(density) { (font * .08f).toPx() }
        val height = kotlin.math.ceil(main.size.height + annotation.size.height + topGap + readingGap).toInt()
        val key = "ruby-${contents.size}"
        builder.withChatLiteral { appendInlineContent(key, "$base ($reading)") }
        contents[key] = InlineTextContent(Placeholder(
            with(density) { width.toSp() }, with(density) { height.toSp() }, PlaceholderVerticalAlign.TextBottom,
        )) {
            val color = style.color.takeUnless { it == androidx.compose.ui.graphics.Color.Unspecified } ?: LocalContentColor.current
            Canvas(Modifier.fillMaxSize()) {
                drawText(annotation, color = color, topLeft = Offset((size.width - annotation.size.width) / 2, topGap))
                drawText(main, color = color, topLeft = Offset((size.width - main.size.width) / 2, topGap + annotation.size.height + readingGap))
            }
        }
    }
}

@Composable
internal fun NativeAcademicProse(body: Element, modifier: Modifier, onClickCitation: (String) -> Unit) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    BoxWithConstraints(modifier) {
        val context = remember(measurer, constraints.maxWidth) { NativeAcademicContext(measurer, constraints.maxWidth) }
        val runs = remember(body) { nativeAcademicRuns(body.childNodes()) }
        CompositionLocalProvider(LocalNativeAcademicContext provides context) {
            Column {
                runs.forEach { run -> when (run) {
                    is NativeAcademicRun.Text -> HtmlInlineGroup(run.nodes, onClickCitation)
                    is NativeAcademicRun.Formula -> MathBlock(run.source)
                } }
            }
        }
    }
}
