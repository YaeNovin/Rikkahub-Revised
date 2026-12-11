package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import me.rerere.material3.hctColorFromComponents
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class QuoteGlyphSamplingTest {
    @Test fun `one pixel texture is evaluated over the whole glyph neighborhood`() {
        val pixels = IntArray(64 * 64) { if (it % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val sampler = QuoteGlyphSampler(64, 64, pixels, Color.Black)
        val a = sampler.sample(Rect(5f, 10f, 25f, 40f))
        val b = sampler.sample(Rect(6f, 10f, 26f, 40f))
        assertEquals(.5, a.luminance, 1e-6)
        assertEquals(a.luminance, b.luminance, 1e-6)
        assertEquals(.5, a.deviation, 1e-6)
    }

    @Test fun `fractional motion is continuous across a hard edge`() {
        val pixels = IntArray(64 * 64) { if (it % 64 < 32) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val sampler = QuoteGlyphSampler(64, 64, pixels, Color.Black)
        val means = (0..2000).map { val x = 20f + it / 100f; sampler.sample(Rect(x - 8, 10f, x + 8, 30f)).luminance }
        assertTrue(means.zipWithNext().all { (a,b) -> b >= a - 1e-5 && b - a < .001 })
    }

    @Test fun `area means keep precision below one encoded sRGB step`() {
        val pixels=IntArray(64*64) { if (it%64 < 32) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val sampler=QuoteGlyphSampler(64,64,pixels,Color.Black)
        val means=(0..256).map { i -> val x=31f+i/256f; sampler.sample(Rect(x-8,10f,x+8,30f)).mean }
        assertEquals(257,means.map { it.red }.distinct().size)
        assertTrue(means.map { it.toColor().toArgb() }.distinct().size < 30)
    }

    @Test fun `strict screen transform accounts for origin scale and fractional scrolling`() {
        val bounds = Rect(10f, 20f, 40f, 50f)
        val mapped = quoteScreenToSource(bounds, Offset(100.25f, 200.5f), Offset(2f, 3f),
            Offset(10f, 20f), Offset(1.5f, 2f), IntSize(200, 300), 600, 1200)
        assertEquals(Rect(220.5f, 481f, 340.5f, 661f), mapped)
        val scrolled = quoteScreenToSource(bounds, Offset(100.25f, 200.25f), Offset(2f, 3f),
            Offset(10f, 20f), Offset(1.5f, 2f), IntSize(200, 300), 600, 1200)
        assertEquals(-.5f, scrolled.top - mapped.top, 1e-5f)
    }

    @Test fun `opposite fallback hues cannot change arcs at partial chroma`() {
        val before = Color(hctColorFromComponents(199.99, 9.0, 55.0).argb)
        val after = Color(hctColorFromComponents(200.01, 9.0, 55.0).argb)
        val a = continuousQuoteColor(before, .15, 20.0, lut, true).toArgb()
        val b = continuousQuoteColor(after, .15, 20.0, lut, true).toArgb()
        assertTrue(listOf(0, 8, 16).all { abs((a ushr it and 255) - (b ushr it and 255)) <= 3 })
    }

    @Test fun `chroma thresholds and wrapped hues have bounded output changes`() {
        for (hue in listOf(0.0, 179.9, 180.1, 359.9)) {
            val sources = (0..400).map { Color(hctColorFromComponents(hue, it / 10.0, 55.0).argb) }
            // HCT inverse emits 8-bit colors, whose *input* chroma may jump by
            // >1 for a requested .1 step. Real area means move continuously
            // between those RGB samples, without quantizing back to ARGB.
            for ((left,right) in sources.zipWithNext()) {
                val values = (0..128).map { i -> continuousQuoteRgb(QuoteRgb.fromColor(left).mix(QuoteRgb.fromColor(right),i/128.0), .1, 0.0,lut,true).toColor().toArgb() }
                for ((a,b) in values.zipWithNext()) {
                    val error = listOf(0,8,16).maxOf { abs((a ushr it and 255) - (b ushr it and 255)) }
                    assertTrue("hue=$hue rgbStep=$error", error <= 3)
                }
            }
        }
    }

    @Test fun `clipped and offscreen neighborhoods retain the nearest background edge`() {
        val sampler = QuoteGlyphSampler(10, 10, IntArray(100) { 0xFFFF0000.toInt() }, Color.Black)
        for (rect in listOf(Rect(-20f,-20f,-5f,-5f), Rect(20f,20f,30f,30f),Rect(-5f,-5f,20f,20f)))
            assertEquals(.2126, sampler.sample(rect).luminance, 1e-4)
    }

    companion object { private val lut by lazy { MaterialQuoteLut.build() } }
}
