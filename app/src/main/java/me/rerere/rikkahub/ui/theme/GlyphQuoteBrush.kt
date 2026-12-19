package me.rerere.rikkahub.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.icu.text.BreakIterator
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import me.rerere.rikkahub.ui.components.ui.GlassBackdrop
import java.util.Locale

internal object QuoteShaderRuntime { var failed by mutableStateOf(false) }
internal data class QuoteGlyph(val start: Int, val end: Int, val line: Int, val bounds: Rect)
internal data class QuoteBrushRange(val start: Int, val end: Int, val brush: ShaderBrush)

/** Geometry belongs to the final layout. Colors belong to shaping/grapheme
 * runs, not to a screen-coordinate ID mask: Android adds private canvas padding
 * while painting text, which must not move a glyph into a neighboring color. */
internal fun quoteGlyphs(layout: TextLayoutResult, owner: GlyphQuoteBrush): List<QuoteGlyph> {
    val text = layout.layoutInput.text
    val ranges = text.spanStyles.filter { owner.owns(it.item.brush) }.sortedBy { it.start }
    if (ranges.isEmpty()) return emptyList()
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text.text) }
    val result = ArrayList<QuoteGlyph>()
    var start = iterator.first(); var end = iterator.next(); var rangeIndex=0
    while (end != BreakIterator.DONE) {
        while (rangeIndex < ranges.size && ranges[rangeIndex].end <= start) rangeIndex++
        if (ranges.getOrNull(rangeIndex)?.let { it.start < end && it.end > start } == true &&
            layout.layoutInput.placeholders.none { it.start < end && it.end > start } &&
            !text.text.substring(start,end).isBlank()) {
            val line = layout.getLineForOffset(start)
            if (line < layout.lineCount && start < layout.getLineEnd(line,visibleEnd=true)) {
                var box = layout.getBoundingBox(start)
                for (i in start+1 until end) {
                    val next = layout.getBoundingBox(i)
                    if (next.width > 0) box = Rect(minOf(box.left,next.left),minOf(box.top,next.top),
                        maxOf(box.right,next.right),maxOf(box.bottom,next.bottom))
                }
                if (box.width > .01f && box.height > .01f && box.bottom > 0 && box.top < layout.size.height) {
                    val previous = result.lastOrNull()
                    if (previous != null && previous.line == line && previous.bounds == box)
                        result[result.lastIndex] = previous.copy(end=end)
                    else result.add(QuoteGlyph(start,end,line,box))
                }
            }
        }
        start=end; end=iterator.next()
    }
    return result
}

/** One stable paint shader per quoted grapheme. Only paint uniforms/pixels
 * change during scrolling; annotation ranges, font shaping and layout do not.
 * Constant shaders are invariant under Android's internal text-canvas offsets. */
internal class GlyphQuoteBrush(private val field: QuoteColorField, private val sampler: QuoteGlyphSampler,
    private val geometry: GlassBackdrop, private val hardware: Boolean) : ShaderBrush() {
    private val children = LinkedHashMap<Pair<Int,Int>,GlyphSolidBrush>()
    private var text = ""
    private var clusters = emptyList<Pair<Int,Int>>()
    private var layout: TextLayoutResult? = null
    internal var glyphs: List<QuoteGlyph> = emptyList(); private set
    private var paints = emptyList<List<GlyphSolidBrush>>()
    internal val usesAgsl get() = children.isNotEmpty() && children.values.all { it.usesAgsl }
    internal var lastColors: List<Color> = emptyList(); private set
    internal var lastSourceBounds: List<Rect> = emptyList(); private set
    internal var shaderSize = Size.Unspecified; private set
    private var previousGeometry: List<Any>? = null
    private val initial = field.lut.color(field.fallbackHue,.1,field.preferLight)
    private val fallback by lazy { Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888).apply { eraseColor(initial) } }

    fun ranges(value: String, start: Int, end: Int): List<QuoteBrushRange> {
        if (text != value) {
            text=value; children.clear()
            val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(value) }
            val all = ArrayList<Pair<Int,Int>>()
            var s=iterator.first(); var e=iterator.next()
            while (e != BreakIterator.DONE) { all.add(s to e); s=e; e=iterator.next() }
            clusters=all
        }
        var lo=0; var hi=clusters.size
        while (lo < hi) { val mid=(lo+hi)/2; if(clusters[mid].second <= start) lo=mid+1 else hi=mid }
        return clusters.asSequence().drop(lo).takeWhile { it.first < end }.map { range ->
            val key=maxOf(range.first,start) to minOf(range.second,end)
            val paint=children.getOrPut(key) { GlyphSolidBrush(this,initial,hardware) }
            QuoteBrushRange(key.first,key.second,paint)
        }.toList()
    }

    fun owns(brush: Brush?): Boolean = brush === this || brush is GlyphSolidBrush && brush.owner === this

    fun onLayout(value: TextLayoutResult) {
        if (layout === value) return
        layout=value; glyphs=quoteGlyphs(value,this)
        val entries=children.entries.sortedBy { it.key.first }
        var cursor=0
        paints=glyphs.map { glyph ->
            while (cursor < entries.size && entries[cursor].key.second <= glyph.start) cursor++
            val group=ArrayList<GlyphSolidBrush>(); var j=cursor
            while (j < entries.size && entries[j].key.first < glyph.end) { group.add(entries[j].value); j++ }
            group
        }
        shaderSize=Size(value.size.width.toFloat(),value.size.height.toFloat())
        previousGeometry=null
    }

    fun position(origin: Offset, scale: Offset) {
        if (glyphs.isEmpty() || geometry.size.width <= 0 || geometry.size.height <= 0 || origin == Offset.Unspecified) return
        val key=listOf(origin,scale,geometry.origin,geometry.screenScale,geometry.size)
        if (previousGeometry == key) return
        previousGeometry=key
        val bounds=glyphs.map { quoteScreenToSource(quoteGlyphNeighborhood(it.bounds),origin,scale,
            geometry.origin,geometry.screenScale,geometry.size,sampler.width,sampler.height) }
        val colors=resolveQuoteGlyphColors(glyphs,bounds,field,sampler)
        lastColors=colors; lastSourceBounds=bounds
        paintColors(colors)
    }

    internal fun paintColors(colors: List<Color>) {
        colors.forEachIndexed { i,color -> paints.getOrNull(i)?.forEach { it.color(color.toArgb()) } }
    }

    override fun createShader(size: Size): Shader = BitmapShader(fallback,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
}

private class GlyphSolidBrush(val owner: GlyphQuoteBrush, initial: Int, hardware: Boolean) : ShaderBrush() {
    private val native: SolidShader33? = if (Build.VERSION.SDK_INT >= 33 && hardware && !QuoteShaderRuntime.failed) {
        try { SolidShader33(initial) } catch (_: RuntimeException) { QuoteShaderRuntime.failed=true; null }
    } else null
    private val bitmap = if (native == null) Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888).apply { eraseColor(initial) } else null
    private val shader = if (Build.VERSION.SDK_INT >= 33 && native != null) native.shader
        else BitmapShader(requireNotNull(bitmap),Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
    private var argb=initial
    val usesAgsl get() = native != null
    fun color(value: Int) {
        if (argb == value) return
        argb=value
        if (Build.VERSION.SDK_INT >= 33 && native != null) native.color(value) else bitmap?.eraseColor(value)
    }
    override fun createShader(size: Size): Shader = shader
}

@RequiresApi(33)
private class SolidShader33(initial: Int) {
    val shader=android.graphics.RuntimeShader("layout(color) uniform half4 ink; half4 main(float2 p) { return ink; }")
    init { color(initial) }
    fun color(argb: Int) { shader.setColorUniform("ink",argb) }
}

internal fun resolveQuoteGlyphColors(glyphs: List<QuoteGlyph>, bounds: List<Rect>, field: QuoteColorField,
    sampler: QuoteGlyphSampler): List<Color> {
    val outside=field.lut.continuousColor(field.fallbackHue,.1,field.preferLight)
    val tint=QuoteRgb.fromColor(field.tint)
    val colors=bounds.map { box ->
        if (box.right < 0 || box.bottom < 0 || box.left > sampler.width || box.top > sampler.height) return@map outside
        val sample=sampler.sample(box)
        val painted=sample.mean.mix(tint,field.tint.alpha.toDouble())
        // Match the native Markdown mask: one polarity is chosen for the
        // captured background, while local luminance only changes tone and
        // hue. Per-glyph threshold switching made strokes look fragmented in
        // WebView when a small bright feature crossed the text.
        continuousQuoteRgb(sample.mean,painted.luminance(),field.fallbackHue,field.lut,
            field.preferLight,sample.deviation*.25*(1-field.tint.alpha))
    }
    return colors.mapIndexed { i,color ->
        val current=glyphs[i]
        var red=color.red; var green=color.green; var blue=color.blue; var sum=1.0
        for (j in listOf(i-1,i+1)) {
            val neighbor=glyphs.getOrNull(j) ?: continue
            if (neighbor.line != current.line) continue
            val distance=kotlin.math.abs(neighbor.bounds.center.x-current.bounds.center.x)
            val weight=.18f*(1-distance/(current.bounds.height*2)).coerceIn(0f,1f)
            red+=colors[j].red*weight; green+=colors[j].green*weight; blue+=colors[j].blue*weight; sum+=weight
        }
        QuoteRgb(red/sum,green/sum,blue/sum).toColor()
    }
}
