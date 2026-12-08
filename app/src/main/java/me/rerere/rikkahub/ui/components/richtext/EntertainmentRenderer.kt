package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.ColorScheme
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.components.webview.WEB_VIEW_ASSET_URL
import me.rerere.rikkahub.ui.theme.contrastingTextColor
import me.rerere.rikkahub.utils.toCssHex
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun entertainmentRenderer(language:String):String?=RendererCatalog.find(normalizeCodeFenceLanguage(language))?.id?.takeIf { it in entertainmentRendererIds }

private class EntertainmentHeightBridge(private val update:(Double,Double)->Unit) {
    @Volatile var active=true
    @android.webkit.JavascriptInterface fun changed(height:Double,width:Double) {
        if(active && height.isFinite() && width.isFinite() && height>0 && height<100_000 && width>0) update(height,width)
    }
}

@Composable
internal fun EntertainmentCodePreview(html:String,onViewCreated:(android.webkit.WebView)->Unit={}) {
    val density=androidx.compose.ui.platform.LocalDensity.current
    var height by remember { mutableStateOf(200.dp) }
    var view by remember { mutableStateOf<android.webkit.WebView?>(null) }
    val bridge=remember(html,density) { EntertainmentHeightBridge { cssHeight,cssWidth ->
        view?.post { view?.let { web -> height=with(density) { (cssHeight*web.width/cssWidth).toFloat().toDp() }.coerceIn(88.dp,3200.dp) } }
    } }
    DisposableEffect(bridge) { onDispose { bridge.active=false } }
    val state=me.rerere.rikkahub.ui.components.webview.rememberWebViewState(data=html,
        baseUrl=WEB_VIEW_ASSET_URL.removeSuffix("/assets"),interfaces=mapOf("RikkaEntertainmentHeight" to bridge),settings={
            blockNetworkLoads=true;allowFileAccess=false;allowContentAccess=false;domStorageEnabled=false
            useWideViewPort=true;loadWithOverviewMode=false;displayZoomControls=false
            javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false)
        })
    val exporting=me.rerere.rikkahub.ui.components.ui.LocalExportContext.current
    me.rerere.rikkahub.ui.components.webview.WebView(state=state,modifier=Modifier.fillMaxWidth(),
        onCreated={view=it;onViewCreated(it)},nativeZoomEnabled=false,deferUntilVisible=!exporting,
        preferParentVerticalScroll=true,transparentBackground=true,previewHeight=height)
}

/** Bounded cache contains only immutable calculation JSON; no Context, WebView or Tyme objects. */
private val baziPreviewCache=object:LinkedHashMap<String,JsonObject>(16,.75f,true){
    override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,JsonObject>?)=size>16
}
internal fun buildEntertainmentRendererHtml(kind:String,source:String,colors:ColorScheme,fontScale:Float=1f):String {
    val data=runCatching {
        val input=compileEntertainmentSpec(kind,source)
        if(kind!="bazi") input else JsonObject(input+ ("result" to synchronized(baziPreviewCache) {
            baziPreviewCache.getOrPut(input.toString()) { BaziCalculator.calculate(input) }
        }))
    }.getOrElse { buildJsonObject { put("error",it.message?:"输入无效") } }
    val assets="$WEB_VIEW_ASSET_URL/html/renderers"
    val scale=fontScale.takeIf { it.isFinite() }?.coerceIn(.5f,3f)?:1f
    val engineScripts=when(kind) {
        "astrology" -> """<script src="$assets/entertainment-v1/astronomy-2.1.19.min.js"></script><script src="$assets/entertainment-v1/astrochart-3.0.2.js"></script>"""
        "zodiac_daily" -> """<script>var module={exports:{}};</script><script src="$assets/tracery-v1/tracery-grammar-2.8.4.js"></script><script>window.tracery=module.exports;window.module=undefined;</script>"""
        else -> ""
    }
    return """<!doctype html><html><head><meta charset="UTF-8"><meta name="rikkahub-preview" content="entertainment-v1">
        <meta name="viewport" content="width=device-width,initial-scale=1,minimum-scale=.25,maximum-scale=8,user-scalable=yes">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' $assets/; style-src 'unsafe-inline'; connect-src 'none'; img-src 'none'; font-src 'none'; base-uri 'none'; form-action 'none'">
        <style>
        :root{--fg:${contrastingTextColor(colors.onSurface,listOf(colors.surface)).toCssHex()};--bg:${colors.surface.toCssHex()};--accent:${colors.primary.toCssHex()};--line:${colors.outline.toCssHex()};--soft:${colors.surfaceContainer.toCssHex()}}
        *{box-sizing:border-box}html,body{margin:0;background:var(--bg);color:var(--fg);font:calc(16px * $scale)/1.65 system-ui,sans-serif}#renderer{padding:12px;overflow-wrap:anywhere}h2{font-size:1.15em;margin:0 0 8px}p{margin:6px 0}.tag{font-size:.8em;color:var(--accent)}
        details{margin:12px 0;border-block-start:1px solid var(--line);padding-block-start:8px}summary{min-height:44px;cursor:pointer;font-weight:600}table{border-collapse:collapse;width:100%;font-size:.9em}th,td{border-block-end:1px solid var(--line);padding:8px;text-align:start;vertical-align:top}th{background:var(--soft)}.table-scroll{overflow:auto;max-width:100%}.pillars{table-layout:fixed;min-width:0}.pillars td,.pillars th{text-align:center;padding:6px 2px}.pillar{font-size:1.65em;font-weight:600;color:var(--accent);letter-spacing:.08em}.meta{font-size:.85em;white-space:pre-wrap}.daily{padding:16px;border-inline-start:3px solid var(--accent);background:var(--soft)}
        .bazi-pillar-details{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,16em),1fr));gap:8px}.bazi-pillar-details section{border:1px solid var(--line);border-radius:8px;padding:10px;min-width:0}.bazi-pillar-details h3{font-size:1em;margin:0}.bazi-relations{display:flex;flex-wrap:wrap;gap:8px}.bazi-relations button{font:inherit;min-height:44px;max-width:100%;padding:8px 12px;overflow-wrap:anywhere;border:1px solid var(--line);border-radius:8px;background:var(--soft);color:var(--fg);text-align:start;cursor:pointer}.bazi-relations button[aria-pressed=true],.is-related{outline:2px solid var(--accent);outline-offset:-2px}.table-scroll:focus-visible,summary:focus-visible,.bazi-relations button:focus-visible{outline:2px solid var(--accent);outline-offset:2px}
        .science-viewport{position:relative;height:min(86vw,560px);min-height:230px;overflow:hidden;border:1px solid var(--line);border-radius:12px}.science-scene{width:600px;height:600px;position:absolute;left:0;top:0;transform-origin:0 0}body[data-scientific-fullscreen] .science-viewport{height:65vh}.science-controls{display:none;gap:6px;margin:8px 0;flex-wrap:wrap}body[data-scientific-fullscreen] .science-controls{display:flex}.science-controls button{min-width:44px;min-height:44px;border:0;background:var(--soft);color:var(--fg);border-radius:8px;cursor:pointer}.science-info{max-width:min(92vw,600px);max-height:80vh;overflow:auto;background:var(--bg);color:var(--fg);border:1px solid var(--line);border-radius:12px}.science-info::backdrop{background:#0008}#render-error{white-space:pre-wrap;color:var(--fg)}svg text{font-family:system-ui,sans-serif}
        </style><script src="$assets/render-controls.js"></script>
        $engineScripts
        <script src="$assets/entertainment-v1/calculate.js"></script><script src="$assets/scientific-gestures-v1.js"></script><script src="$assets/entertainment-v1/preview.js"></script>
        </head><body data-entertainment-kind="$kind"><main id="renderer"></main><pre id="render-error" hidden></pre><script>
        window.__rikkaRenderStatus='loading';try{RikkaEntertainmentPreview(JSON.parse(${data.toString().toJavaScriptStringLiteral()}));}catch(e){window.__rikkaRenderStatus='error';const p=document.getElementById('render-error');p.hidden=false;p.textContent=String(e.message||e);}
        </script></body></html>""".trimIndent()
}
