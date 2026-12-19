package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.atan2
import kotlin.math.cos
import me.rerere.material3.defaultCam16ShaderParameters
import me.rerere.material3.hctColorFromArgb

/** Area statistics shared by all text on a background. Fractional integral-image
 * queries are continuous as text crosses pixel boundaries; no snapped sample,
 * per-stroke hue choice, angular fallback branch, or delayed position is used. */
internal class QuoteGlyphSampler(val width: Int, val height: Int, pixels: IntArray, base: Color) {
    private val stride = width + 1
    // Small neighborhoods near the bottom of a large image subtract large
    // prefixes. Float rounding there can invent chroma/variance in flat areas.
    private val sums = Array(4) { DoubleArray(stride * (height + 1)) }
    init {
        require(width > 0 && height > 0 && pixels.size == width * height)
        for (y in 0 until height) {
            val row = DoubleArray(4)
            for (x in 0 until width) {
                val c = Color(pixels[y * width + x]).compositeOver(base)
                val r = linear(c.red); val g = linear(c.green); val b = linear(c.blue)
                val luma = .2126 * r + .7152 * g + .0722 * b
                for (channel in 0..3) {
                    row[channel] += when(channel) { 0 -> r; 1 -> g; 2 -> b; else -> luma*luma }
                    val i = (y + 1) * stride + x + 1
                    sums[channel][i] = sums[channel][i - stride] + row[channel]
                }
            }
        }
    }

    fun sample(bounds: Rect): QuoteGlyphStatistics {
        val left = bounds.left.toDouble().coerceIn(0.0, width - .5)
        val right = bounds.right.toDouble().coerceIn(left + .5, width.toDouble())
        val top = bounds.top.toDouble().coerceIn(0.0, height - .5)
        val bottom = bounds.bottom.toDouble().coerceIn(top + .5, height.toDouble())
        val area = (right - left) * (bottom - top)
        fun integral(channel: Int, x: Double, y: Double): Double {
            val xx = x.coerceIn(0.0, width.toDouble()); val yy = y.coerceIn(0.0, height.toDouble())
            val x0 = floor(xx).toInt(); val y0 = floor(yy).toInt()
            val x1 = (x0 + 1).coerceAtMost(width); val y1 = (y0 + 1).coerceAtMost(height)
            val fx = xx - x0; val fy = yy - y0; val s = sums[channel]
            return (s[y0 * stride + x0] * (1 - fx) + s[y0 * stride + x1] * fx) * (1 - fy) +
                (s[y1 * stride + x0] * (1 - fx) + s[y1 * stride + x1] * fx) * fy
        }
        fun mean(channel: Int) = ((integral(channel, right, bottom) - integral(channel, left, bottom) -
            integral(channel, right, top) + integral(channel, left, top)) / area).coerceIn(0.0, 1.0)
        val r = mean(0); val g = mean(1); val b = mean(2)
        val y = .2126 * r + .7152 * g + .0722 * b
        return QuoteGlyphStatistics(QuoteRgb(encoded(r), encoded(g), encoded(b)), y,
            sqrt((mean(3) - y * y).coerceAtLeast(0.0)))
    }

    companion object {
        private fun linear(x: Float): Double = if (x <= .04045f) x / 12.92 else ((x + .055) / 1.055).pow(2.4)
        private fun encoded(x: Double): Double = (if (x <= .0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - .055).coerceIn(0.0, 1.0)
    }
}

internal data class QuoteRgb(val red: Double, val green: Double, val blue: Double) {
    fun mix(other: QuoteRgb, fraction: Double) = QuoteRgb(red+(other.red-red)*fraction,
        green+(other.green-green)*fraction,blue+(other.blue-blue)*fraction)
    fun mixLinear(other: QuoteRgb, fraction: Double): QuoteRgb {
        fun channel(a: Double,b: Double): Double {
            fun linear(v: Double)=if(v<=.04045) v/12.92 else ((v+.055)/1.055).pow(2.4)
            val value=linear(a)*(1-fraction)+linear(b)*fraction
            return if(value<=.0031308) 12.92*value else 1.055*value.pow(1/2.4)-.055
        }
        return QuoteRgb(channel(red,other.red),channel(green,other.green),channel(blue,other.blue))
    }
    fun toColor() = Color(red.toFloat().coerceIn(0f,1f),green.toFloat().coerceIn(0f,1f),blue.toFloat().coerceIn(0f,1f))
    fun luminance(): Double {
        fun linear(x: Double) = if (x <= .04045) x/12.92 else ((x+.055)/1.055).pow(2.4)
        return .2126*linear(red)+.7152*linear(green)+.0722*linear(blue)
    }
    companion object { fun fromColor(c: Color) = QuoteRgb(c.red.toDouble(),c.green.toDouble(),c.blue.toDouble()) }
}

internal data class QuoteGlyphStatistics(val mean: QuoteRgb, val luminance: Double, val deviation: Double)

/** The text ink with the strongest contrast changes polarity at the WCAG
 * crossover. Use a glyph-area luminance, not the average of the whole photo. */
internal fun quotePrefersLightInk(luminance: Double): Boolean = luminance.coerceIn(0.0, 1.0) < .179

/** Blend rendered RGB results instead of shortest-arc angles. In particular,
 * crossing the opposite hue at partial confidence can never select a new arc. */
internal fun continuousQuoteColor(source: Color, luminance: Double, fallbackHue: Double,
    lut: MaterialQuoteLut, preferLight: Boolean, texture: Double = 0.0): Color =
    continuousQuoteRgb(QuoteRgb.fromColor(source),luminance,fallbackHue,lut,preferLight,texture).toColor()

internal fun continuousQuoteRgb(source: QuoteRgb, luminance: Double, fallbackHue: Double,
    lut: MaterialQuoteLut, preferLight: Boolean, texture: Double = 0.0): QuoteRgb {
    val hct = quoteCam16(source)
    val confidence = ((hct.second - 2.0) / 8.0).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    val y = luminance.coerceIn(0.0, 1.0)
    // High local texture reduces chroma; it must not brighten or darken the
    // ink independently of the actual background under the glyph.
    val texturePenalty = texture.coerceIn(0.0, .5)
    val chroma = (6.0 + hct.second * .7).coerceIn(8.0, 44.0) * (1.0 - texturePenalty)
    // A small quantization margin keeps the final 8-bit wallpaper texture
    // above normal-text contrast after it is encoded to ARGB.
    val contrastFloor = QUOTE_GRADIENT_MIN_CONTRAST
    fun candidate(atChroma: Double): QuoteRgb {
        val fallback = lut.continuousColor(fallbackHue, y, preferLight, minOf(8.0, atChroma))
        val actual = lut.continuousColor(hct.first, y, preferLight, atChroma)
        return fallback.mix(actual, confidence)
    }
    fun readable(color: QuoteRgb) = contrastFromLuminances(color.luminance().toFloat(), y.toFloat()) >= contrastFloor
    val full = candidate(chroma)
    if (readable(full)) return full
    val neutral = candidate(0.0)
    if (readable(neutral)) {
        // Find the most saturated readable color continuously. Quantized chroma
        // steps created visible hue jumps while a glyph crossed narrow features.
        var low = 0.0
        var high = chroma
        repeat(12) {
            val middle = (low + high) * .5
            if (readable(candidate(middle))) low = middle else high = middle
        }
        return candidate(low)
    }
    // The neutral endpoint always offers a readable foreground, even for
    // mid-tone pixels where a saturated ink cannot meet the contrast target.
    return if (preferLight) QuoteRgb.fromColor(Color.White) else QuoteRgb.fromColor(Color.Black)
}

private val quoteViewingConditions by lazy { defaultCam16ShaderParameters() }

/** MCU CAM16 forward transform, using unquantized floating-point area means.
 * Rounding the mean to ARGB before CAM16 amplifies 8-bit steps at low chroma. */
internal fun quoteCam16(color: QuoteRgb): Pair<Double, Double> {
    fun linear(x: Double): Double = if (x <= .04045) x / 12.92 else ((x + .055) / 1.055).pow(2.4)
    val r = linear(color.red); val g = linear(color.green); val b = linear(color.blue)
    val x = 100 * (.41233895*r + .35762064*g + .18051042*b)
    val y = 100 * (.2126*r + .7152*g + .0722*b)
    val z = 100 * (.01932141*r + .11916382*g + .95034478*b)
    val v = quoteViewingConditions
    fun response(c: Double, d: Float): Double {
        val cone = c * d
        val a = (v.fl * kotlin.math.abs(cone) / 100).pow(.42)
        return kotlin.math.sign(cone) * 400 * a / (a + 27.13)
    }
    val rr = response(.401288*x + .650173*y - .051461*z, v.rgbD[0])
    val gg = response(-.250268*x + 1.204414*y + .045854*z, v.rgbD[1])
    val bb = response(-.002079*x + .048952*y + .953127*z, v.rgbD[2])
    val a = (11*rr - 12*gg + bb) / 11; val c = (rr + gg - 2*bb) / 9
    val hue = (Math.toDegrees(atan2(c,a)) + 360) % 360
    val j = (((2*rr+gg+.05*bb)*v.nbb/v.aw).coerceAtLeast(0.0)).pow((v.c*v.z).toDouble())
    val t = 50000.0/13 * .25*(cos(Math.toRadians(hue)+2)+3.8)*v.nc*v.ncb*sqrt(a*a+c*c) /
        (rr+gg+1.05*bb+.305).coerceAtLeast(.00001)
    val chroma = t.coerceAtLeast(0.0).pow(.9)*(1.64-.29.pow(v.n.toDouble())).pow(.73)*sqrt(j)
    return hue to chroma
}

internal fun mixQuoteColors(a: Color, b: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t,
        a.blue + (b.blue - a.blue) * t)
}

internal fun quoteGlyphNeighborhood(bounds: Rect): Rect = Rect(bounds.left - bounds.height * .2f,
    bounds.top - bounds.height * .12f, bounds.right + bounds.height * .2f, bounds.bottom + bounds.height * .12f)

internal fun quoteScreenToSource(bounds: Rect, targetOrigin: androidx.compose.ui.geometry.Offset,
    targetScale: androidx.compose.ui.geometry.Offset, backgroundOrigin: androidx.compose.ui.geometry.Offset,
    backgroundScale: androidx.compose.ui.geometry.Offset, backgroundSize: androidx.compose.ui.unit.IntSize,
    width: Int, height: Int): Rect {
    val sx = width / (backgroundSize.width * backgroundScale.x)
    val sy = height / (backgroundSize.height * backgroundScale.y)
    return Rect((targetOrigin.x + bounds.left * targetScale.x - backgroundOrigin.x) * sx,
        (targetOrigin.y + bounds.top * targetScale.y - backgroundOrigin.y) * sy,
        (targetOrigin.x + bounds.right * targetScale.x - backgroundOrigin.x) * sx,
        (targetOrigin.y + bounds.bottom * targetScale.y - backgroundOrigin.y) * sy)
}
