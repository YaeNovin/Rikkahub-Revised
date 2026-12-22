package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import me.rerere.material3.hctColorFromComponents
import me.rerere.material3.hctColorFromArgb
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class QuoteGlyphSamplingTest {
    @Test fun `RGB interpolation includes green and preserves both endpoints`() {
        val start = QuoteRgb(.12, .22, .32)
        val end = QuoteRgb(.82, .72, .62)
        for (fraction in listOf(0.0, .25, .5, 1.0)) {
            val mixed = start.mix(end, fraction)
            assertEquals(start.red * (1 - fraction) + end.red * fraction, mixed.red, 1e-12)
            assertEquals(start.green * (1 - fraction) + end.green * fraction, mixed.green, 1e-12)
            assertEquals(start.blue * (1 - fraction) + end.blue * fraction, mixed.blue, 1e-12)
        }
    }

    @Test fun `gradient ink polarity follows each local background and preserves contrast`() {
        val backgrounds = listOf(
            Color(0xFF202838), Color(0xFF7198C3), Color(0xFF747474), Color(0xFFE8EDF4), Color.White,
        )
        for (background in backgrounds) {
            val luminance = wcagRelativeLuminance(background).toDouble()
            val lightInk = quotePrefersLightInk(luminance)
            val ink = continuousQuoteColor(background, luminance, 260.0, lut, lightInk, texture = .2)
            assertTrue("$ink on $background", wcagContrastRatio(ink, background) >= 4.49f)
            assertEquals(luminance < .179, lightInk)
            assertEquals(lightInk, wcagRelativeLuminance(ink).toDouble() > luminance)
        }
        assertTrue(quotePrefersLightInk(.17899))
        assertFalse(quotePrefersLightInk(.17901))
    }

    @Test fun `reference wallpaper swatches keep local quote ink readable after the light scrim`() {
        // 40px square means sampled from the supplied RikkaHub_1788010707612.png.
        val samples = listOf(
            0xFFFBFCFE.toInt(), 0xFFAAB3BF.toInt(), 0xFF838EA2.toInt(), 0xFFC7A7A5.toInt(),
            0xFF315F3A.toInt(), 0xFF04172B.toInt(), 0xFF141E23.toInt(), 0xFFD1D4E4.toInt(),
            0xFFDCBAB1.toInt(), 0xFF86ABD7.toInt(), 0xFF5A637A.toInt(), 0xFF8E9CBA.toInt(),
        ).map(::Color)
        val inks = samples.mapIndexed { index, sample ->
            val overlayAlpha = if (index < 6) .06f else .12f
            val painted = Color.White.copy(alpha = overlayAlpha).compositeOver(sample)
            val luminance = wcagRelativeLuminance(painted).toDouble()
            continuousQuoteColor(sample, luminance, 270.0, lut, quotePrefersLightInk(luminance)) to painted
        }
        for ((ink, painted) in inks) {
            assertTrue("$ink on reference sample $painted", wcagContrastRatio(ink, painted) >= 4.49f)
        }
        assertNotEquals(inks[0].first, inks[5].first)
        assertTrue(wcagRelativeLuminance(inks[0].first) < wcagRelativeLuminance(inks[0].second))
        assertTrue(wcagRelativeLuminance(inks[5].first) > wcagRelativeLuminance(inks[5].second))
    }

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
                for ((index, pair) in values.zipWithNext().withIndex()) {
                    val (a,b) = pair
                    val error = listOf(0,8,16).maxOf { abs((a ushr it and 255) - (b ushr it and 255)) }
                    assertTrue("hue=$hue index=$index rgbStep=$error a=$a b=$b", error <= 3)
                }
            }
        }
    }

    @Test fun `clipped and offscreen neighborhoods retain the nearest background edge`() {
        val sampler = QuoteGlyphSampler(10, 10, IntArray(100) { 0xFFFF0000.toInt() }, Color.Black)
        for (rect in listOf(Rect(-20f,-20f,-5f,-5f), Rect(20f,20f,30f,30f),Rect(-5f,-5f,20f,20f)))
            assertEquals(.2126, sampler.sample(rect).luminance, 1e-4)
    }

    @Test fun `small regions far from the integral origin do not invent chroma or texture`() {
        val sampler=QuoteGlyphSampler(512,1024,IntArray(512*1024) { 0xFFB7A79F.toInt() },Color.Black)
        val first=sampler.sample(Rect(1.25f,1.5f,3.75f,4.25f))
        val last=sampler.sample(Rect(507.25f,1018.5f,509.75f,1021.25f))
        assertEquals(first.mean.red,last.mean.red,1e-8)
        assertEquals(first.mean.green,last.mean.green,1e-8)
        assertEquals(first.mean.blue,last.mean.blue,1e-8)
        assertTrue(last.deviation < .0001)
    }

    @Test fun `pale source colors stay colored without being forced to maximum saturation`() {
        for(hue in listOf(25.0,130.0,260.0)) {
            val pale=Color(hctColorFromComponents(hue,12.0,65.0).argb)
            val vivid=Color(hctColorFromComponents(hue,65.0,65.0).argb)
            val a=hctColorFromArgb(continuousQuoteColor(pale,.25,hue,lut,false).toArgb())
            val b=hctColorFromArgb(continuousQuoteColor(vivid,.25,hue,lut,false).toArgb())
            assertTrue("hue=$hue chroma=${a.chroma}",a.chroma in 12.0..36.0)
            assertTrue("hue=$hue pale=${a.chroma} vivid=${b.chroma}",b.chroma > a.chroma+2)
        }
    }

    @Test fun `neutral gradients retain luminance changes through previously clipped regions`() {
        for(light in listOf(true,false)) {
            val ranges=if(light) listOf(110..145,160..195,215..250) else listOf(8..40,45..75,80..110)
            for(range in ranges) {
                val colors=range.map { gray ->
                    val source=QuoteRgb(gray/255.0,gray/255.0,gray/255.0)
                    continuousQuoteRgb(source,source.luminance(),270.0,lut,
                        quotePrefersLightInk(source.luminance())).toColor().toArgb()
                }
                val spread=listOf(0,8,16).maxOf { shift ->
                    colors.maxOf { it ushr shift and 255 }-colors.minOf { it ushr shift and 255 }
                }
                assertTrue("light=$light gray=$range distinct=${colors.distinct().size} spread=$spread",spread>=3)
            }
        }
    }

    @Test fun `near neutral wallpaper does not acquire a vivid fallback color`() {
        for(source in listOf(Color(0xFFB7B2AF),Color(0xFFCCD0D4),Color(0xFF787878))) {
            for(light in listOf(true,false)) {
                val input=quoteCam16(QuoteRgb.fromColor(source))
                val ink=continuousQuoteColor(source,wcagRelativeLuminance(source).toDouble(),300.0,lut,light)
                val actual=hctColorFromArgb(ink.toArgb())
                assertTrue("source=$input inkChroma=${actual.chroma}",actual.chroma<=maxOf(12.0,input.second*1.25))
            }
        }
    }

    companion object { private val lut by lazy { MaterialQuoteLut.build() } }
}
