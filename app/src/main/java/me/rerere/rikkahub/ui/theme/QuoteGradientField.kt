package me.rerere.rikkahub.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Spatial filtering precedes color selection. Small strokes in a photograph
 * cannot select independent ink colors; large regions still vary within a glyph.
 * All calculations retain fractional RGB until the final texture is encoded. */
internal fun quoteGradientSample(sampler: QuoteGlyphSampler, x: Float, y: Float, radius: Float): QuoteGlyphStatistics {
    val r = radius.coerceAtLeast(1f)
    val fine = sampler.sample(Rect(x-r, y-r, x+r, y+r))
    val wide = sampler.sample(Rect(x-r*3, y-r*3, x+r*3, y+r*3))
    // Variance, rather than standard deviation, avoids a sqrt cusp where a
    // uniform neighborhood first touches a hard edge.
    // Confidence changes on the broad scale too; a fine window meeting an edge
    // must not abruptly switch the weight of the two differently colored means.
    val detail = .12 / (1 + wide.deviation * wide.deviation * 24)
    val mean = wide.mean.mix(fine.mean, detail)
    return QuoteGlyphStatistics(mean, mean.luminance(), wide.deviation*(1-detail)+fine.deviation*detail)
}

internal data class QuoteGradientKey(val tint: androidx.compose.ui.graphics.Color, val radius: Int)

internal class QuoteGradientField(val bitmap: Bitmap) {
    val dataUrl: String by lazy {
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)); out.toByteArray()
        }
        "data:image/png;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }
}

/** A transform of paragraph drawing coordinates, never of TextPaint shader
 * coordinates. In particular, Android's private topPadding is not added here. */
internal data class QuoteGradientTransform(val offset: Offset, val step: Offset) {
    fun at(point: Offset) = Offset(offset.x + point.x*step.x, offset.y + point.y*step.y)
}

internal fun quoteGradientTransform(origin: Offset, scale: Offset, backgroundOrigin: Offset,
    backgroundScale: Offset, backgroundSize: IntSize, textureSize: IntSize): QuoteGradientTransform? {
    val values = listOf(origin.x,origin.y,scale.x,scale.y,backgroundOrigin.x,backgroundOrigin.y,
        backgroundScale.x,backgroundScale.y)
    if (values.any { !it.isFinite() } || scale.x <= 0 || scale.y <= 0 || backgroundScale.x <= 0 ||
        backgroundScale.y <= 0 || backgroundSize.width <= 0 || backgroundSize.height <= 0 ||
        textureSize.width <= 0 || textureSize.height <= 0) return null
    val x = textureSize.width/(backgroundSize.width*backgroundScale.x)
    val y = textureSize.height/(backgroundSize.height*backgroundScale.y)
    return QuoteGradientTransform(Offset((origin.x-backgroundOrigin.x)*x,(origin.y-backgroundOrigin.y)*y),
        Offset(scale.x*x,scale.y*y))
}

internal fun quoteGradientRadius(emPx: Float, backgroundWidth: Int, sampleWidth: Int): Int =
    (emPx.coerceIn(8f,256f)*.16f*sampleWidth/backgroundWidth.coerceAtLeast(1)).roundToInt().coerceIn(1,48)
