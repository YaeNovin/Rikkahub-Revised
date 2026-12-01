package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.components.webview.WebView
import me.rerere.rikkahub.ui.components.webview.rememberWebViewState
import me.rerere.rikkahub.ui.components.webview.WEB_VIEW_BASE_URL
import me.rerere.rikkahub.data.render.compileScientificSpec
import me.rerere.rikkahub.ui.components.webview.WEB_VIEW_ASSET_URL
import me.rerere.rikkahub.ui.theme.contrastingTextColor
import me.rerere.rikkahub.utils.toCssHex
import kotlinx.serialization.json.*

internal fun scientificRenderer(language: String): String? = me.rerere.rikkahub.data.render.RendererCatalog
    .find(normalizeCodeFenceLanguage(language))?.id?.takeIf { it in me.rerere.rikkahub.data.render.scientificRendererIds }

internal fun buildScientificRendererHtml(id: String, source: String, colors: ColorScheme,
    errorMessage: String = "科学图形无法绘制，请切换源码检查输入。", fontScale: Float = 1f): String {
    val data = runCatching { compileScientificSpec(id, source) }.getOrElse {
        buildJsonObject { put("error", it.message ?: "Invalid scientific input") }
    }.toString().toJavaScriptStringLiteral()
    val scale = fontScale.takeIf { it.isFinite() }?.coerceIn(0.5f, 3f) ?: 1f
    val foreground = contrastingTextColor(colors.onSurface, listOf(colors.surface)).toCssHex()
    val assets = "$WEB_VIEW_ASSET_URL/html/renderers"
    val sky = id == "sky_map"
    return """
        <!DOCTYPE html><html><head><meta charset="UTF-8">
        <meta name="rikkahub-preview" content="scientific-v1">
        <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' $WEB_VIEW_ASSET_URL/; style-src 'unsafe-inline' $WEB_VIEW_ASSET_URL/; img-src ${if (sky) "data:" else "'none'"}; connect-src ${if (sky) "$assets/sky-v1/data/" else "'none'"}; worker-src ${if (sky) "$assets/sky-v1/vendor/maplibre-gl-6.4.1/" else "'none'"}; font-src 'none'; base-uri 'none'; form-action 'none'">
        <link rel="stylesheet" href="$assets/scientific-v1.css">
        <style>:root{--fg:$foreground;--bg:${colors.surface.toCssHex()};--line:${colors.outline.toCssHex()};--accent:${colors.primary.toCssHex()};--text-scale:$scale}</style>
        ${if (id == "scientific_chart") "<script src=\"$assets/echarts.min.js\"></script>" else ""}
        ${if (sky) """
        <link rel="stylesheet" href="$assets/sky-v1/vendor/maplibre-gl-6.4.1/maplibre-gl.css">
        <script src="$assets/sky-v1/vendor/d3-celestial-0.7.35/d3-3.5.17.min.js"></script>
        <script src="$assets/sky-v1/vendor/d3-celestial-0.7.35/celestial.min.js"></script>
        <script src="$assets/sky-offline-v1.js"></script>
        """ else ""}
        <script src="$assets/render-controls.js"></script>
        <script src="$assets/scientific-gestures-v1.js"></script>
        <script src="$assets/scientific-v1.js"></script></head><body><main id="renderer"></main><pre id="render-error" hidden></pre>
        <script>window.__rikkaRenderStatus='loading';
        (async function(){try{const data=JSON.parse($data);if(data.error)throw new Error(data.error);
        await window.RikkaScience.render(document.getElementById('renderer'),data);window.__rikkaRenderStatus='ready';
        }catch(e){window.__rikkaRenderStatus='error';document.getElementById('renderer').hidden=true;
        const error=document.getElementById('render-error');error.hidden=false;error.textContent=${errorMessage.toJavaScriptStringLiteral()}+'\n'+String(e.message||e).slice(0,400);}})();</script>
        </body></html>
    """.trimIndent()
}

/** A passive image in chat; fullscreen installs the renderer's own gestures. */
@Composable
internal fun ScientificCodePreview(html: String, onViewCreated: (android.webkit.WebView) -> Unit = {}) {
    val exporting = me.rerere.rikkahub.ui.components.ui.LocalExportContext.current
    val state = rememberWebViewState(data = html, baseUrl = WEB_VIEW_BASE_URL, settings = {
        useWideViewPort = true
        loadWithOverviewMode = false
        blockNetworkLoads = true
        allowFileAccess = false
        allowContentAccess = false
        domStorageEnabled = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
    })
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        WebView(
            state = state,
            onCreated = onViewCreated,
            nativeZoomEnabled = false,
            deferUntilVisible = !exporting,
            preferParentVerticalScroll = true,
            transparentBackground = true,
            modifier = Modifier.fillMaxWidth(),
            previewHeight = (maxWidth * 0.85f).coerceIn(220.dp, 380.dp),
        )
    }
}
