package me.rerere.rikkahub.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.material3.hctColorFromArgb
import me.rerere.material3.hctColorFromComponents
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

internal const val QUOTE_LUT_WIDTH = 362 // Wrapped hue columns on both sides.
internal const val QUOTE_LUT_HEIGHT = 256
internal const val QUOTE_GRADIENT_MIN_CONTRAST = 4.6

internal fun quoteSourceHue(hue: Double, chroma: Double, fallback: Double): Double {
    val fraction = ((chroma - 4) / 8).coerceIn(0.0, 1.0)
    val smooth = fraction * fraction * (3 - 2 * fraction)
    val distance = ((hue - fallback + 540) % 360 + 360) % 360 - 180
    return ((fallback + distance * smooth) % 360 + 360) % 360
}

internal fun quoteToneFromLuminance(y: Double): Double =
    if (y > 216.0 / 24389.0) 116.0 * Math.cbrt(y) - 16 else y * 24389.0 / 27.0

internal fun quoteLuminanceFromTone(tone: Double): Double =
    if (tone > 8) ((tone + 16) / 116).pow(3) else tone * 27 / 24389

/** A common polarity prevents dark/light islands inside individual glyphs.
 * Within that bank, tone follows local luminance continuously. Arbitrary photos
 * cannot simultaneously guarantee vivid color and 4.5:1 at every pixel. */
internal fun quoteForegroundTone(luminance: Double, preferLight: Boolean): Double {
    val target = if (preferLight) (luminance + .05) * 4.5 - .05 else (luminance + .05) / 4.5 - .05
    val tone = quoteToneFromLuminance(target.coerceIn(0.0, 1.0))
    return if (preferLight) tone.coerceIn(60.0, 90.0) else tone.coerceIn(25.0, 50.0)
}

/** Use the local background luminance to reach normal-text contrast instead of
 * clamping mid-tone photos to decorative, low-contrast text tones. */
internal fun quoteGradientForegroundTone(luminance: Double, preferLight: Boolean): Double {
    val y=luminance.coerceIn(0.0,1.0)
    val target = if (preferLight) (y + .05) * QUOTE_GRADIENT_MIN_CONTRAST - .05
        else (y + .05) / QUOTE_GRADIENT_MIN_CONTRAST - .05
    return quoteToneFromLuminance(target.coerceIn(0.0,1.0))
}

/** This table is indexed by color, not screen position. Its resolution does not
 * define the glyph/background region; no spatial sampling grid is enlarged. */
internal class MaterialQuoteLut private constructor(val pixels: IntArray, private val bundled: Map<Int, IntArray> = emptyMap()) {
    val bitmap: Bitmap by lazy { Bitmap.createBitmap(pixels, QUOTE_LUT_WIDTH, QUOTE_LUT_HEIGHT, Bitmap.Config.ARGB_8888) }

    private val neutral by lazy { bundled[0] ?: buildPixels(0.0) }
    private val moderate by lazy { bundled[24] ?: buildPixels(24.0) }
    private val colorful by lazy { bundled[64] ?: buildPixels(64.0) }

    fun continuousColor(hue: Double, luminance: Double, preferLight: Boolean, chroma: Double = 120.0): QuoteRgb {
        if(chroma<24.0) return interpolate(neutral,hue,luminance,preferLight).mix(
            interpolate(moderate,hue,luminance,preferLight),(chroma/24.0).coerceIn(0.0,1.0))
        if (chroma < 120.0) {
            if(chroma>=64.0) return interpolate(colorful,hue,luminance,preferLight).mix(
                interpolate(pixels,hue,luminance,preferLight),(chroma-64.0)/56.0)
            val fraction = ((chroma-24.0)/40.0).coerceIn(0.0,1.0)
            return interpolate(moderate,hue,luminance,preferLight).mix(
                interpolate(colorful,hue,luminance,preferLight),fraction)
        }
        return interpolate(pixels,hue,luminance,preferLight)
    }

    private fun interpolate(pixels: IntArray, hue: Double, luminance: Double, preferLight: Boolean): QuoteRgb {
        val x = ((hue % 360 + 360) % 360) + 1
        val y = quoteGradientForegroundTone(luminance, preferLight) / 100 * (QUOTE_LUT_HEIGHT - 1)
        val left = floor(x).toInt(); val top = floor(y).toInt(); val bottom = (top + 1).coerceAtMost(255)
        val fx = x - left; val fy = y - top
        fun channel(shift: Int): Double {
            fun value(row: Int, column: Int) = (pixels[row * QUOTE_LUT_WIDTH + column] ushr shift and 255).toDouble()
            return (((value(top,left)*(1-fx)+value(top,left+1)*fx)*(1-fy)+
                (value(bottom,left)*(1-fx)+value(bottom,left+1)*fx)*fy)/255)
        }
        return QuoteRgb(channel(16),channel(8),channel(0))
    }

    fun color(hue: Double, luminance: Double, preferLight: Boolean = luminance < .179): Int {
        val x = ((hue % 360 + 360) % 360) + 1
        val y = quoteForegroundTone(luminance, preferLight) / 100 * (QUOTE_LUT_HEIGHT - 1)
        val left = floor(x).toInt(); val top = floor(y).toInt(); val right = left + 1; val bottom = (top + 1).coerceAtMost(255)
        fun mix(a: Int, b: Int, amount: Double): Int {
            fun channel(shift: Int) = ((((a ushr shift) and 255) * (1 - amount) + ((b ushr shift) and 255) * amount).roundToInt()).coerceIn(0, 255)
            return (255 shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
        return mix(mix(pixels[top * QUOTE_LUT_WIDTH + left], pixels[top * QUOTE_LUT_WIDTH + right], x - left),
            mix(pixels[bottom * QUOTE_LUT_WIDTH + left], pixels[bottom * QUOTE_LUT_WIDTH + right], x - left), y - top)
    }

    companion object {
        // Shared color tables stay bounded and are reused by every paragraph.
        private var shared: MaterialQuoteLut? = null
        private val sharedLock = Any()
        suspend fun get(assets: android.content.res.AssetManager? = null,
            onAssetStatus: ((String) -> Unit)? = null): MaterialQuoteLut = withContext(Dispatchers.Default) {
            synchronized(sharedLock) {
                shared ?: (if (assets != null) try {
                    val loaded = assets.open("colors/quote-material-hct-v1.bin").use(::fromCompressed)
                    onAssetStatus?.invoke("lut-asset-loaded")
                    loaded
                } catch (error: java.io.IOException) {
                    onAssetStatus?.invoke("lut-asset-fallback:${error.javaClass.simpleName}:${error.message}")
                    null
                } catch (error: IllegalArgumentException) {
                    onAssetStatus?.invoke("lut-asset-fallback:${error.javaClass.simpleName}:${error.message}")
                    null
                } else null)
                    .let { it ?: build() }.also { shared = it }
            }
        }
        /** Exact MCU results precomputed on the host; format and size are bounded.
         * A missing asset retains the existing deterministic runtime algorithm. */
        internal fun fromCompressed(source: java.io.InputStream): MaterialQuoteLut {
            // AAPT removes the .gz suffix and decompresses the asset in the APK.
            // Host tests/reproducible generation still use the compressed file.
            val buffered = source.buffered()
            buffered.mark(2)
            val gzip = buffered.read() == 0x1f && buffered.read() == 0x8b
            buffered.reset()
            val decoded = if (gzip) java.util.zip.GZIPInputStream(buffered) else buffered
            return java.io.DataInputStream(decoded).use { input ->
                require(input.readInt() == 0x514C5554 && input.readInt() == 1)
                require(input.readInt() == QUOTE_LUT_WIDTH && input.readInt() == QUOTE_LUT_HEIGHT)
                require(input.readInt() == 4)
                val banks = linkedMapOf<Int, IntArray>()
                for (expected in listOf(120, 0, 24, 64)) {
                    require(input.readInt() == expected)
                    banks[expected] = IntArray(QUOTE_LUT_WIDTH * QUOTE_LUT_HEIGHT) { input.readInt() }
                }
                require(input.read() == -1)
                MaterialQuoteLut(banks.getValue(120), banks)
            }
        }
        internal fun build(): MaterialQuoteLut {
            return MaterialQuoteLut(buildPixels(120.0))
        }
        private fun buildPixels(chroma: Double): IntArray {
            val pixels = IntArray(QUOTE_LUT_WIDTH * QUOTE_LUT_HEIGHT)
            for (hue in 0 until 360) {
                for (row in 0 until QUOTE_LUT_HEIGHT) {
                    val tone = row * 100.0 / (QUOTE_LUT_HEIGHT - 1)
                    pixels[row * QUOTE_LUT_WIDTH + hue + 1] = hctColorFromComponents(hue.toDouble(), chroma, tone).argb
                }
            }
            for (row in 0 until QUOTE_LUT_HEIGHT) {
                pixels[row * QUOTE_LUT_WIDTH] = pixels[row * QUOTE_LUT_WIDTH + 360]
                pixels[row * QUOTE_LUT_WIDTH + 361] = pixels[row * QUOTE_LUT_WIDTH + 1]
            }
            return pixels
        }
    }
}

internal fun materialQuoteColor(source: Color, tint: Color, base: Color, fallbackHue: Double, lut: MaterialQuoteLut,
    preferLight: Boolean? = null): Color {
    // Android UI compositing happens in the destination color space. Only WCAG
    // luminance is linearized; do not accidentally blend UI layers in linear RGB.
    val painted = source.compositeOver(base)
    val contrastBackground = tint.compositeOver(painted)
    val hct = hctColorFromArgb(painted.toArgb())
    val luminance = wcagRelativeLuminance(contrastBackground).toDouble()
    return Color(lut.color(quoteSourceHue(hct.hue, hct.chroma, fallbackHue), luminance, preferLight ?: (luminance < .179)))
}
