package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import me.rerere.material3.hctColorFromArgb
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MaterialQuoteLutTest {
    private val lut get() = shared

    @Test fun `bundled color table exactly matches the current MCU algorithm`() {
        val file = java.io.File("src/main/assets/colors/quote-material-hct-v1.bin.gz")
        val actual = file.inputStream().use(MaterialQuoteLut::fromCompressed)
        val uncompressed = file.inputStream().use { java.util.zip.GZIPInputStream(it).readBytes() }
        val packaged = uncompressed.inputStream().use(MaterialQuoteLut::fromCompressed)
        assertArrayEquals(lut.pixels, actual.pixels)
        assertArrayEquals(actual.pixels, packaged.pixels)
        for (chroma in listOf(0.0, 8.0, 24.0, 40.0, 64.0, 100.0, 120.0))
            for (hue in 0 until 360 step 7) for (light in listOf(false, true))
                for (candidate in listOf(actual, packaged)) assertEquals(lut.continuousColor(hue.toDouble(), .12, light, chroma),
                    candidate.continuousColor(hue.toDouble(), .12, light, chroma))
    }

    @Test fun `D65 reference colors retain their CAM16 hue and vividness on light and dark surfaces`() {
        for (argb in listOf(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFF00FFFF, 0xFFFFFF00, 0xFFFF00FF)) {
            val source = Color(argb)
            for (background in listOf(Color.Black, Color.White)) {
                val expectedHue = hctColorFromArgb(source.toArgb()).hue
                val actual = Color(lut.color(expectedHue, wcagRelativeLuminance(background).toDouble()))
                val hct = hctColorFromArgb(actual.toArgb())
                val distance = abs(hct.hue - expectedHue).let { minOf(it, 360 - it) }
                assertTrue("hue drift $distance", distance < 2)
                assertTrue(hct.chroma >= 20)
                assertTrue(wcagContrastRatio(actual, background) >= 4.49f)
            }
        }
    }

    @Test fun `hue wrap is seamless and the neutral fallback is deterministic`() {
        assertEquals(lut.color(0.0, .01), lut.color(360.0, .01))
        assertEquals(lut.color(-.01, .2), lut.color(359.99, .2))
        val actual = materialQuoteColor(Color.Gray, Color.Transparent, Color.White, 270.0, lut)
        val hue = hctColorFromArgb(actual.toArgb()).hue
        assertTrue(abs(hue - 270) < 2)
    }

    @Test fun `neutral boundaries blend along the short hue arc instead of switching abruptly`() {
        assertEquals(350.0, quoteSourceHue(10.0, 4.0, 350.0), 1e-8)
        assertEquals(10.0, quoteSourceHue(10.0, 12.0, 350.0), 1e-8)
        assertEquals(0.0, quoteSourceHue(10.0, 8.0, 350.0), 1e-8)
        val before = quoteSourceHue(100.0, 7.99, 20.0)
        val after = quoteSourceHue(100.0, 8.01, 20.0)
        assertTrue(abs(after - before) < 1.0)
    }

    @Test fun `luminance changes cannot flip the selected polarity or jump tone`() {
        for (light in listOf(true, false)) {
            val values = (0..10000).map { quoteForegroundTone(it / 10000.0, light) }
            assertTrue(values.all { if (light) it in 60.0..90.0 else it in 25.0..50.0 })
            assertTrue(values.zipWithNext().all { (a,b) -> b >= a && b - a < .2 })
        }
    }

    @Test fun `perceptual luminance axis matches standard Lstar reference values`() {
        assertEquals(0.0, quoteToneFromLuminance(0.0), 1e-9)
        assertEquals(100.0, quoteToneFromLuminance(1.0), 1e-9)
        assertEquals(50.0, quoteToneFromLuminance(.1841865185), 1e-7)
        for (i in 0..100) assertEquals(i.toDouble(), quoteToneFromLuminance(quoteLuminanceFromTone(i.toDouble())), 1e-8)
    }

    @Test fun `texture fallback preserves aspect ratio and never fabricates resolution`() {
        assertEquals(129 to 65, quoteFallbackSize(129, 65))
        assertEquals(460 to 1024, quoteFallbackSize(1260, 2800))
        assertEquals(1024 to 460, quoteFallbackSize(2800, 1260))
    }

    @Test fun `alpha and bubble tint use the painted background for contrast`() {
        val source = Color(0x80FF3300)
        val light = materialQuoteColor(source, Color.White, Color.White, 270.0, lut)
        val dark = materialQuoteColor(source, Color.Black, Color.White, 270.0, lut)
        assertTrue(wcagContrastRatio(light, Color.White) >= 4.49)
        assertTrue(wcagContrastRatio(dark, Color.Black) >= 4.49)
        assertNotEquals(light, dark)
    }

    @Test fun `gradient tones reach the contrast target on each polarity bank`() {
        for (light in listOf(true, false)) {
            val range = if (light) 0..1789 else 1790..10000
            val tones = range.map { quoteGradientForegroundTone(it / 10000.0, light) }
            assertTrue(tones.zipWithNext().all { (a, b) -> b >= a && b - a < .2 })
            assertTrue(tones.all { it in 0.0..100.0 })
        }
        assertTrue(quoteGradientForegroundTone(.1789, true) > 95.0)
        assertTrue(quoteGradientForegroundTone(.1790, false) < 5.0)
    }

    @Test fun `gradient chroma interpolation is continuous across every LUT bank`() {
        for(light in listOf(true,false)) for(chroma in listOf(24.0,64.0,120.0)) {
            val a=lut.continuousColor(285.0,.15,light,chroma-.001)
            val b=lut.continuousColor(285.0,.15,light,chroma+.001)
            assertTrue("light=$light chroma=$chroma before=$a after=$b",
                maxOf(abs(a.red-b.red),abs(a.green-b.green),abs(a.blue-b.blue))<.001)
        }
    }

    companion object { private val shared by lazy { MaterialQuoteLut.build() } }
}
