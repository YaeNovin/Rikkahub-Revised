package me.rerere.rikkahub.ui.components.richtext

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.data.render.LocalFontStyle
import kotlin.math.max

internal data class LocalFontInk(val leftPx: Float = 0f, val rightPx: Float = 0f, val lineHeight: TextUnit = TextUnit.Unspecified)

/** Use Compose's already-cached typeface; do not decode a second copy of a font.
 * Only local prose owns this extra space. Inline math/ruby retain their metrics. */
@Composable
internal fun rememberLocalFontInk(text: AnnotatedString, style: TextStyle, fonts: Map<LocalFontStyle, FontFamily>): LocalFontInk {
    val spans = remember(text, fonts, style) {
        val localRanges = text.getStringAnnotations(RESOLVED_LOCAL_FONT_TAG, 0, text.length)
        val protectedRanges = text.getStringAnnotations(0, text.length).filter {
            it.tag == CHAT_LITERAL_TAG || it.tag == "androidx.compose.foundation.text.inlineContent"
        }
        // A preview can supply an already resolved face from a test/import
        // context. Measure its actual local font as well, without publishing
        // it in the application's installed-font registry.
        text.spanStyles.filter { span -> span.item.fontFamily != null &&
            (span.item.fontFamily in fonts.values ||
                localRanges.any { it.start < span.end && it.end > span.start } &&
                protectedRanges.none { it.start < span.end && it.end > span.start })
        }.flatMap { font ->
            val variants = text.spanStyles.filter { it.start < font.end && it.end > font.start &&
                (it.item.fontWeight != null || it.item.fontStyle != null) }.map { it.item }
            (listOf(font.item) + variants).map { variant ->
                AnnotatedString.Range(font.item.copy(fontWeight = variant.fontWeight ?: style.fontWeight,
                    fontStyle = variant.fontStyle ?: style.fontStyle), font.start, font.end)
            }.distinct()
        }
    }
    if (spans.isEmpty()) return LocalFontInk()
    val resolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val faces = spans.map { span -> resolver.resolve(span.item.fontFamily,
        span.item.fontWeight ?: style.fontWeight ?: FontWeight.Normal,
        span.item.fontStyle ?: style.fontStyle ?: FontStyle.Normal).value as? Typeface }
    return remember(text, style, density, faces) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bounds = Rect()
        var left = 0f; var right = 0f; var height = 0f
        spans.forEachIndexed { index, span ->
            paint.typeface = faces[index] ?: return@forEachIndexed
            paint.textSize = with(density) { (span.item.fontSize.takeIf { it.isSpecified }
                ?: style.fontSize.takeIf { it.isSpecified } ?: 16.sp).toPx() }
            paint.fontFeatureSettings = span.item.fontFeatureSettings ?: style.fontFeatureSettings
            val fm = paint.fontMetrics
            height = max(height, fm.descent - fm.ascent)
            Regex("\\S+").findAll(text.text.substring(span.start, span.end)).forEach { match ->
                val word = match.value
                paint.getTextBounds(word, 0, word.length, bounds)
                left = max(left, -bounds.left.toFloat())
                right = max(right, bounds.right - paint.measureText(word))
                height = max(height, max(-bounds.top.toFloat(), -fm.ascent) + max(bounds.bottom.toFloat(), fm.descent))
            }
        }
        LocalFontInk(left, right, with(density) { height.toSp() })
    }
}
