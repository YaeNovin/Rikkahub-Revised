package me.rerere.rikkahub.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class QuoteGradientFieldTest {
    @Test fun `mask foreground clears source shaders without changing font metrics`() {
        val shader=Brush.horizontalGradient(listOf(Color.Red,Color.Blue))
        val original=SpanStyle(brush=shader,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        val masked=original.copy(color=Color.Transparent,background=Color.Transparent,shadow=null)
        assertNull(masked.brush)
        assertEquals(original.fontWeight,masked.fontWeight)
        assertNull(TextStyle(brush=shader).copy(color=Color.Transparent).brush)
    }
    @Test fun `texture transform uses physical pixel centers and no font padding`() {
        val transform=quoteGradientTransform(Offset(93.25f,126.5f),Offset(1.25f,1.5f),
            Offset(10f,20f),Offset(2f,2f),IntSize(200,400),IntSize(100,200))!!
        val local=Offset(20.5f,40.5f)
        val physical=Offset(93.25f+local.x*1.25f,126.5f+local.y*1.5f)
        assertEquals(Offset((physical.x-10)/4,(physical.y-20)/4),transform.at(local))
        val moved=quoteGradientTransform(Offset(93.25f,126.75f),Offset(1.25f,1.5f),
            Offset(10f,20f),Offset(2f,2f),IntSize(200,400),IntSize(100,200))!!
        assertEquals(.0625f,moved.at(local).y-transform.at(local).y,1e-6f)
    }

    @Test fun `invalid geometry falls back instead of producing an invalid matrix`() {
        fun transform(origin: Offset,scale: Offset,size: IntSize) = quoteGradientTransform(origin,scale,
            Offset.Zero,Offset(1f,1f),size,IntSize(10,20))
        assertNull(transform(Offset.Unspecified,Offset(1f,1f),IntSize(10,20)))
        assertNull(transform(Offset.Zero,Offset(0f,1f),IntSize(10,20)))
        assertNull(transform(Offset.Zero,Offset(1f,1f),IntSize.Zero))
    }

    @Test fun `fine alternating texture cannot stripe the glyph color field`() {
        val sampler=QuoteGlyphSampler(128,128,IntArray(128*128) {
            if (it%2 == 0) 0xFF102080.toInt() else 0xFFF0A020.toInt()
        },Color.Black)
        val values=(0..128).map { quoteGradientSample(sampler,48+it/32f,64f,4f).mean }
        assertTrue(values.zipWithNext().all { (a,b) ->
            maxOf(abs(a.red-b.red),abs(a.green-b.green),abs(a.blue-b.blue)) < 1e-4
        })
    }

    @Test fun `broad color boundary remains visible inside a glyph neighborhood`() {
        val sampler=QuoteGlyphSampler(128,64,IntArray(128*64) {
            if (it%128 < 64) 0xFF102080.toInt() else 0xFFF0A020.toInt()
        },Color.Black)
        val left=quoteGradientSample(sampler,52f,32f,3f).mean
        val right=quoteGradientSample(sampler,76f,32f,3f).mean
        assertTrue(abs(left.red-right.red) > .5)
        val means=(0..2048).map { quoteGradientSample(sampler,55+it/128f,32f,3f).mean.red }
        val steps=means.zipWithNext().map { (a,b) -> b-a }
        assertTrue("max=${steps.max()} min=${steps.min()}",steps.all { it >= -1e-4 && it < .004 })
        // Refining motion must reduce the maximum change proportionally. An
        // encoded-color threshold jump would stay the same at finer sampling.
        val coarse=(0..1024).map { quoteGradientSample(sampler,55+it/64f,32f,3f).mean.red }
            .zipWithNext().maxOf { (a,b) -> b-a }
        assertTrue(steps.max()<coarse*.56)
    }

    @Test fun `emoji remain self colored while arrows accents RTL and rare CJK remain text`() {
        for (value in listOf("👩‍🔬","🙂","✅","🇨🇳","1\uFE0F\u20E3","©\uFE0F","\n")) assertFalse(value,quoteGradientText(value))
        for (value in listOf("𠮷","é","a\u0308","→","ع","字","1","©\uFE0E")) assertTrue(value,quoteGradientText(value))
    }

    @Test fun `filter radius scales with font and captured background size`() {
        assertEquals(quoteGradientRadius(48f,1080,512),quoteGradientRadius(96f,2160,512))
        assertTrue(quoteGradientRadius(96f,1080,512) > quoteGradientRadius(48f,1080,512))
    }
}
