package me.rerere.rikkahub.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.isSpecified
import me.rerere.rikkahub.ui.components.ui.GlassBackdrop
import me.rerere.rikkahub.utils.textClusterRanges
import kotlin.math.ceil
import kotlin.math.floor

/** Color Emoji retain their own paint; supplementary letters (e.g. 𠮷) do not
 * get mistaken for Emoji. This is conservative around explicit emoji sequences. */
internal fun quoteGradientText(value: String): Boolean = value.isNotBlank() &&
    value.codePoints().noneMatch { it == 0xFE0F || it == 0x200D || it == 0x20E3 ||
        (it > 0x39 && '\uFE0E' !in value && me.rerere.rikkahub.ui.components.richtext.isEmojiLeadingCodePoint(it)) }

/** TextPaint uses this stable shader only as an on/off mask. The spatial shader
 * is evaluated outside Android's padded font canvas, in the enclosing paragraph.
 * Original Text retains selection, links, Emoji and inline composable children. */
internal class QuoteMaskBrush(initial: Int, private var field: QuoteGradientField,
    private val background: GlassBackdrop, private val view: android.view.View) : ShaderBrush() {
    private val pixel = Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888).apply { eraseColor(initial) }
    private val solid = BitmapShader(pixel,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
    // Keep the same ShaderSpan paint path as the original Text. Replacing a
    // shader span with Color.White changes Android font rasterization/hinting.
    private val whiteBrush = object : ShaderBrush() {
        private val bitmap=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        private val shader=BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        override fun createShader(size: Size): Shader = shader
    }
    private var colorShader = BitmapShader(field.bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
    private val colorPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = colorShader }
    private var previousField: QuoteGradientField? = null
    private var previousShader: BitmapShader? = null
    private val previousPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val matrix = Matrix()
    private val matrixValues = FloatArray(9)
    private val clip = android.graphics.Rect()
    private val windowPosition = IntArray(2)
    private val bounds = android.graphics.RectF()
    private val fallbackColor = initial
    private var hidden = false
    private var input: TextLayoutResult? = null
    internal var maskLayout: TextLayoutResult? = null; private set
    internal var lastTransform: QuoteGradientTransform? = null; private set
    internal var layoutMismatch = false; private set
    internal var lastDrawUsedGradient = false; private set
    private var cachedText = ""
    private var clusters = emptyList<IntRange>()

    fun ranges(text: String, start: Int, end: Int): List<IntRange> {
        if (cachedText != text) { cachedText=text; clusters=text.textClusterRanges() }
        var lo=0; var hi=clusters.size
        while(lo<hi) { val mid=(lo+hi)/2; if(clusters[mid].last<start) lo=mid+1 else hi=mid }
        val result=ArrayList<IntRange>()
        for(i in lo until clusters.size) {
            val range=clusters[i]
            if(range.first>=end) break
            if(range.first<start || range.last>=end || !quoteGradientText(text.substring(range))) continue
            val previous=result.lastOrNull()
            if(previous != null && previous.last+1 == range.first) result[result.lastIndex]=previous.first..range.last
            else result.add(range)
        }
        return result
    }
    override fun createShader(size: Size): Shader = solid
    fun fallback() = setHidden(false)
    fun updateField(next: QuoteGradientField): Boolean {
        if (field === next) return false
        previousField=field; previousShader=colorShader
        field=next
        colorShader=BitmapShader(next.bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        colorPaint.shader=colorShader
        return true
    }
    fun finishTransition() { previousField=null; previousShader=null; previousPaint.shader=null }
    private fun setHidden(value: Boolean) {
        if (hidden != value) { hidden=value; pixel.eraseColor(if(value) android.graphics.Color.TRANSPARENT else fallbackColor) }
    }

    fun onLayout(layout: TextLayoutResult) {
        if (input === layout) return
        input=layout; maskLayout=null; layoutMismatch=false; fallback()
        val value=layout.layoutInput
        if (value.text.spanStyles.none { it.item.brush === this }) return
        try {
            // Keep all shaping/font spans and placeholders. Drop interactive
            // annotations so a hovered/pressed link cannot recolor this mask.
            val styles=value.text.spanStyles.map { range ->
                // A mask must keep shaping metrics while removing every paint
                // source from the original span. Retaining the old brush here
                // makes TextMeasurer produce a different layout on some Android
                // font stacks and sends the whole quote back to solid fallback.
                AnnotatedString.Range(range.item.copy(brush=null).copy(
                    color=Color.Transparent,
                    background=Color.Transparent,
                    shadow=null,
                ),range.start,range.end)
            }.toMutableList()
            value.text.getLinkAnnotations(0,value.text.length).forEach { link ->
                link.item.styles?.style?.let { style -> styles.add(AnnotatedString.Range(
                    style.copy(brush=null).copy(color=Color.Transparent,background=Color.Transparent,shadow=null),link.start,link.end)) }
            }
            value.text.spanStyles.filter { it.item.brush === this }.forEach { range ->
                styles.add(AnnotatedString.Range(SpanStyle(brush=whiteBrush,alpha=1f),range.start,range.end))
            }
            val text=AnnotatedString(value.text.text,styles,value.text.paragraphStyles)
            val mask=TextMeasurer(value.fontFamilyResolver,value.density,value.layoutDirection,cacheSize=0).measure(
                text=text,style=value.style.copy(brush=null).copy(color=Color.Transparent,shadow=null),
                overflow=value.overflow,softWrap=value.softWrap,maxLines=value.maxLines,
                placeholders=value.placeholders,constraints=value.constraints)
            // An unsupported link metric or asynchronous font must fall back to
            // visible solid text, rather than painting a shifted/empty mask.
            val matches=kotlin.math.abs(mask.size.width-layout.size.width) <= 1 &&
                kotlin.math.abs(mask.size.height-layout.size.height) <= 1 &&
                mask.lineCount == layout.lineCount &&
                mask.placeholderRects.size == layout.placeholderRects.size &&
                mask.placeholderRects.zip(layout.placeholderRects).all { (a,b) ->
                    val right = b
                    if (a == null || right == null) a == null && right == null else
                        kotlin.math.abs(a.left-right.left) <= 1f && kotlin.math.abs(a.top-right.top) <= 1f &&
                            kotlin.math.abs(a.right-right.right) <= 1f && kotlin.math.abs(a.bottom-right.bottom) <= 1f
                } && (0 until mask.lineCount).all {
                    kotlin.math.abs(mask.getLineBaseline(it)-layout.getLineBaseline(it)) <= 1f &&
                        kotlin.math.abs(mask.getLineLeft(it)-layout.getLineLeft(it)) <= 1f &&
                        kotlin.math.abs(mask.getLineRight(it)-layout.getLineRight(it)) <= 1f &&
                        mask.getLineStart(it) == layout.getLineStart(it) && mask.getLineEnd(it) == layout.getLineEnd(it)
                }
            if (matches) maskLayout=mask else layoutMismatch=true
        } catch (_: RuntimeException) { maskLayout=null }
        catch (_: OutOfMemoryError) { maskLayout=null }
    }

    fun draw(scope: ContentDrawScope, origin: Offset, scale: Offset, blend: Float = 1f, content: () -> Unit) {
        lastDrawUsedGradient=false
        val mask=maskLayout
        val transform=quoteGradientTransform(origin,scale,background.origin,background.screenScale,background.size,
            IntSize(field.bitmap.width,field.bitmap.height))
        lastTransform=transform
        val canvas=scope.drawContext.canvas.nativeCanvas
        val hasClip=canvas.getClipBounds(clip)
        // Background bounds locate the texture, not the visible window. Pixels
        // beyond a cropped/inset background still use BitmapShader's edge clamp.
        val window=view.rootView
        window.getLocationOnScreen(windowPosition)
        val viewport=quoteMaskViewport(origin,scale,Offset(windowPosition[0].toFloat(),windowPosition[1].toFloat()),
            Offset(1f,1f),IntSize(window.width,window.height))
        val ink=with(scope) { mask?.layoutInput?.style?.fontSize?.takeIf { it.isSpecified }?.toPx() ?: 96f }*2
        val visible=hasClip && mask != null && clip.intersect(-ink.toInt(),-ink.toInt(),
            mask.size.width+ink.toInt(),mask.size.height+ink.toInt()) && viewport != null &&
            clip.intersect(floor(viewport.left).toInt(),floor(viewport.top).toInt(),
                ceil(viewport.right).toInt(),ceil(viewport.bottom).toInt())
        if (mask == null || transform == null || !visible) { fallback(); content(); return }
        // BitmapShader maps source pixels to paragraph coordinates. Filtering
        // interpolates continuously at fractional positions without lagging text.
        matrixValues[0]=1/transform.step.x; matrixValues[2]=-transform.offset.x/transform.step.x
        matrixValues[4]=1/transform.step.y; matrixValues[5]=-transform.offset.y/transform.step.y; matrixValues[8]=1f
        matrix.setValues(matrixValues); colorShader.setLocalMatrix(matrix)
        val priorField=previousField
        val priorShader=previousShader
        val blending=priorField != null && priorShader != null && blend < 1f
        if (blending) {
            val prior=quoteGradientTransform(origin,scale,background.origin,background.screenScale,background.size,
                IntSize(priorField!!.bitmap.width,priorField.bitmap.height))!!
            matrixValues[0]=1/prior.step.x; matrixValues[2]=-prior.offset.x/prior.step.x
            matrixValues[4]=1/prior.step.y; matrixValues[5]=-prior.offset.y/prior.step.y
            matrix.setValues(matrixValues); priorShader!!.setLocalMatrix(matrix)
            previousPaint.shader=priorShader
        }
        colorPaint.alpha=if(blending) (blend.coerceIn(0f,1f)*255).toInt() else 255
        // Both offscreen buffers are bounded by the visible canvas clip, never
        // by a potentially thousands-of-lines-long message's full height.
        setHidden(true)
        content()
        try {
            // Do not switch a long paragraph/high-resolution viewport to solid
            // ink merely because its display-list clip exceeds a pixel budget.
            // Bounded strips preserve the same screen-space transform throughout.
            val stripHeight=(1_000_000/clip.width().coerceAtLeast(1)).coerceAtLeast(1)
            var top=clip.top
            while (top<clip.bottom) {
                val bottom=minOf(top+stripHeight,clip.bottom)
                bounds.set(clip.left.toFloat(),top.toFloat(),clip.right.toFloat(),bottom.toFloat())
                val checkpoint=canvas.save()
                try {
                    canvas.clipRect(bounds)
                    canvas.saveLayer(bounds,null)
                    if (blending) canvas.drawRect(bounds,previousPaint)
                    canvas.drawRect(bounds,colorPaint)
                    val inner=canvas.saveLayer(bounds,maskPaint)
                    try { with(scope) { drawText(mask) } }
                    finally { canvas.restoreToCount(inner) }
                } finally { canvas.restoreToCount(checkpoint) }
                top=bottom
            }
            lastDrawUsedGradient=true
        } catch (_: RuntimeException) {
            // Keep the established readable solid fallback for this frame, but
            // retry on the next draw. A transient hardware layer failure must
            // not permanently disable gradients for the rest of the message.
            fallback()
            content()
            return
        } catch (_: OutOfMemoryError) {
            fallback()
            content()
            return
        }
    }
}
