package me.rerere.rikkahub.ui.components.richtext

import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Density
import ru.noties.jlatexmath.JLatexMathDrawable
import ru.noties.jlatexmath.JLatexMathSplitter

fun assumeLatexSize(latex: String, fontSize: Float): Rect? {
    return latexRenderCandidates(latex).firstNotNullOfOrNull { candidate ->
        runCatching {
            JLatexMathDrawable.builder(candidate)
                .textSize(fontSize)
                .padding(0)
                .build()
                .bounds
        }.getOrNull()
    }
}

/** Measure and paint the same drawable, including its limits and a small line gap. */
internal fun mathInlineContent(
    drawable: JLatexMathDrawable, density: Density, fontSizePx: Float, maximumWidth: Int? = null,
): InlineTextContent {
    val gapPx = kotlin.math.ceil(fontSizePx * .12f).coerceAtLeast(1f)
    val width = drawable.bounds.width().coerceAtLeast(1)
    val viewport = minOf(width, maximumWidth?.coerceAtLeast(1) ?: width)
    return InlineTextContent(Placeholder(
        with(density) { viewport.toSp() },
        with(density) { (drawable.bounds.height() + 2 * gapPx).toSp() },
        PlaceholderVerticalAlign.TextCenter,
    )) {
        Box(Modifier.fillMaxSize().padding(vertical = with(density) { gapPx.toDp() })) {
            LatexDrawable(drawable, if (viewport < width) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
        }
    }
}

@Composable
fun LatexText(
    latex: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current
) {
    val style = style.merge(
        fontSize = fontSize,
        color = color
    )
    val density = LocalDensity.current

    val drawable = remember(latex, style, density) {
        runCatching {
            with(density) {
                getLatexDrawable(
                    latex = latex,
                    fontSize = style.fontSize.toPx(),
                    color = style.color.toArgb(),
                    background = style.background.toArgb()
                )
            }
        }.onFailure {
            it.printStackTrace()
        }.getOrNull()
    }

    if (drawable != null) {
        with(density) {
            Canvas(
                modifier = modifier
                    .size(
                        width = drawable.bounds.width().toDp(),
                        height = drawable.bounds.height().toDp()
                    )
            ) {
                drawable.draw(drawContext.canvas.nativeCanvas)
            }
        }
    } else {
        Text(
            text = latexReadableFallback(latex),
            style = style,
            modifier = modifier
        )
    }
}

fun getLatexDrawable(
    latex: String,
    fontSize: Float,
    color: Int,
    background: Int
): JLatexMathDrawable? {
    return latexRenderCandidates(latex).firstNotNullOfOrNull { candidate ->
        runCatching {
            JLatexMathDrawable.builder(candidate)
                .textSize(fontSize)
                .color(color)
                .background(background)
                .padding(0)
                .align(JLatexMathDrawable.ALIGN_LEFT)
                .build()
        }.getOrNull()
    }
}

/**
 * 将一条行内公式按顶层运算符水平拆分为多段 Drawable，
 * 以便在文本流中换行，避免单体公式过长被挤出屏幕。
 * 拆分失败时返回空列表，调用方需自行回退。
 */
fun splitLatex(
    latex: String,
    maxWidthPx: Float,
    fontSize: Float,
    color: Int
): List<JLatexMathDrawable> {
    return latexRenderCandidates(latex).firstNotNullOfOrNull { candidate ->
        runCatching {
            JLatexMathSplitter.split(candidate, maxWidthPx, fontSize, color)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }.orEmpty()
}

@Composable
fun LatexDrawable(
    drawable: JLatexMathDrawable,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    with(density) {
        Canvas(
            modifier = modifier.size(
                width = drawable.bounds.width().toDp(),
                height = drawable.bounds.height().toDp()
            )
        ) {
            drawable.draw(drawContext.canvas.nativeCanvas)
        }
    }
}
