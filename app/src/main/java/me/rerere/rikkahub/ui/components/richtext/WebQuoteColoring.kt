package me.rerere.rikkahub.ui.components.richtext

import android.webkit.WebView
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.ui.components.ui.LocalExportContext
import me.rerere.rikkahub.ui.theme.*
import org.json.JSONObject

/** Shared filtered texture, transferred once. Only the viewport transform
 * changes during scrolling. WebView bridge updates remain asynchronous. */
@Composable
internal fun WebQuoteColoring(view: WebView?, loading: Boolean, origin: State<Offset>, screenScale: State<Offset>) {
    val enabled = LocalChatInlineOptions.current.quotedText && !LocalExportContext.current
    val palette = rememberQuoteColorField(enabled, needsTexture = false)
    val density = LocalDensity.current.density
    val emPx = 16*density*LocalDensity.current.fontScale
    var revision by remember(view) { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> revision++ }
        view?.addOnLayoutChangeListener(listener)
        onDispose { view?.removeOnLayoutChangeListener(listener) }
    }
    LaunchedEffect(view, loading, palette, density, emPx) {
        if (view == null || loading) return@LaunchedEffect
        if (palette == null) {
            view.evaluateJavascript("window.RikkaQuoteGlyphs?.reset();document.getElementById('rikka-spatial-quote-style')?.remove()", null)
            return@LaunchedEffect
        }
        val (source, field) = palette
        val url = try { withContext(Dispatchers.Default) { source.gradient(field.tint,emPx).dataUrl } }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: RuntimeException) { return@LaunchedEffect }
        catch (_: OutOfMemoryError) { return@LaunchedEffect }
        view.evaluateJavascript("window.RikkaQuoteGlyphs?.setField(${JSONObject.quote(url)})",null)
        snapshotFlow { listOf(origin.value, screenScale.value, source.geometry.origin, source.geometry.size, source.geometry.screenScale, revision) }
            .conflate().collect {
                withFrameNanos { }
                val position = origin.value
                if (position == Offset.Unspecified || source.geometry.size.width <= 0 || source.geometry.size.height <= 0) return@collect
                val sx=density*screenScale.value.x; val sy=density*screenScale.value.y
                if (!sx.isFinite() || !sy.isFinite() || sx <= 0 || sy <= 0) return@collect
                val backdrop=source.geometry
                val data=JSONObject().put("left",(backdrop.origin.x-position.x)/sx)
                    .put("top",(backdrop.origin.y-position.y)/sy)
                    .put("width",backdrop.size.width*backdrop.screenScale.x/sx)
                    .put("height",backdrop.size.height*backdrop.screenScale.y/sy)
                view.evaluateJavascript("window.RikkaQuoteGlyphs?.gradient($data)", null)
            }
    }
}
