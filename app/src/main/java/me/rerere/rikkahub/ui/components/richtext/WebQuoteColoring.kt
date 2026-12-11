package me.rerere.rikkahub.ui.components.richtext

import android.webkit.WebView
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.suspendCancellableCoroutine
import me.rerere.rikkahub.ui.components.ui.LocalExportContext
import me.rerere.rikkahub.ui.theme.*
import org.json.JSONArray

/** Batched glyph geometry and CSS updates only. Shares native area statistics;
 * no JS image decoder, per-WebView integral images, or per-character bridge. */
@Composable
internal fun WebQuoteColoring(view: WebView?, loading: Boolean, origin: State<Offset>, screenScale: State<Offset>) {
    val enabled = LocalChatInlineOptions.current.quotedText && !LocalExportContext.current
    val palette = rememberQuoteColorField(enabled, needsTexture = false)
    val density = LocalDensity.current.density
    var revision by remember(view) { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> revision++ }
        view?.addOnLayoutChangeListener(listener)
        onDispose { view?.removeOnLayoutChangeListener(listener) }
    }
    LaunchedEffect(view, loading, palette, density) {
        if (view == null || loading) return@LaunchedEffect
        if (palette == null) {
            view.evaluateJavascript("window.RikkaQuoteGlyphs?.reset();document.getElementById('rikka-spatial-quote-style')?.remove()", null)
            return@LaunchedEffect
        }
        val (source, field) = palette
        val sampler = try { source.glyphSampler() }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: RuntimeException) { return@LaunchedEffect }
        catch (_: OutOfMemoryError) { return@LaunchedEffect }
        suspend fun evaluate(script: String): String = suspendCancellableCoroutine { continuation ->
            view.evaluateJavascript(script) { if (continuation.isActive) continuation.resumeWith(Result.success(it)) }
        }
        snapshotFlow { listOf(origin.value, screenScale.value, source.geometry.origin, source.geometry.size, source.geometry.screenScale, revision) }
            .conflate().collect {
                withFrameNanos { }
                val position = origin.value
                if (position == Offset.Unspecified || source.geometry.size.width <= 0 || source.geometry.size.height <= 0) return@collect
                val result = evaluate("JSON.stringify(window.RikkaQuoteGlyphs?.measure()||[])")
                val decoded = org.json.JSONTokener(result).nextValue() as? String ?: return@collect
                val rows = JSONArray(decoded)
                val latestPosition = origin.value
                val glyphs = (0 until rows.length()).map { i ->
                    val b = rows.getJSONArray(i)
                    val box = Rect(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat())
                    QuoteGlyph(i, i + 1, (box.top * 2).toInt(), box)
                }
                val bounds = glyphs.map { glyph ->
                    quoteScreenToSource(quoteGlyphNeighborhood(glyph.bounds), latestPosition,
                        Offset(density * screenScale.value.x, density * screenScale.value.y), source.geometry.origin,
                        source.geometry.screenScale, source.geometry.size, sampler.width, sampler.height)
                }
                val colors = resolveQuoteGlyphColors(glyphs, bounds, field, sampler)
                val payload = JSONArray(colors.map { "#%06x".format(it.toArgb() and 0xFFFFFF) })
                view.evaluateJavascript("window.RikkaQuoteGlyphs?.paint($payload)", null)
            }
    }
}
