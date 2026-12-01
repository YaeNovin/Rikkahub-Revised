package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.ColorScheme
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.render.compileTracerySpec
import me.rerere.rikkahub.data.render.traceryAliases
import me.rerere.rikkahub.ui.components.webview.WEB_VIEW_ASSET_URL
import me.rerere.rikkahub.ui.theme.contrastingTextColor
import me.rerere.rikkahub.utils.toCssHex

internal fun isTraceryRenderer(language: String): Boolean = normalizeCodeFenceLanguage(language) in traceryAliases

internal fun buildTraceryRendererHtml(source: String, colors: ColorScheme, fontScale: Float=1f): String {
    val data=runCatching { compileTracerySpec(source) }.getOrElse { buildJsonObject { put("error",it.message?:"Tracery 输入无效") } }
        .toString().toJavaScriptStringLiteral()
    val scale=fontScale.takeIf { it.isFinite() }?.coerceIn(.5f,3f)?:1f
    val assets="$WEB_VIEW_ASSET_URL/html/renderers"
    val foreground=contrastingTextColor(colors.onSurface,listOf(colors.surface)).toCssHex()
    return """
        <!doctype html><html><head><meta charset="UTF-8"><meta name="rikkahub-preview" content="tracery-v1">
        <meta name="viewport" content="width=device-width,initial-scale=1,minimum-scale=.25,maximum-scale=8,user-scalable=yes">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' $assets/; worker-src $assets/tracery-worker-v1.js; style-src 'unsafe-inline'; connect-src 'none'; img-src 'none'; font-src 'none'; base-uri 'none'; form-action 'none'">
        <style>
        :root{--fg:$foreground;--bg:${colors.surface.toCssHex()};--accent:${colors.primary.toCssHex()};--line:${colors.outline.toCssHex()}}
        *{box-sizing:border-box}html,body{margin:0;background:var(--bg);color:var(--fg);font-family:system-ui,sans-serif;font-size:calc(16px * $scale);line-height:1.65}
        #renderer{padding:12px;overflow-wrap:anywhere}h2{margin:0 0 6px;font-size:1.1em}.tracery-caption,.tracery-meta{margin:4px 0;font-size:.85em}
        .tracery-controls{display:none;gap:6px;flex-wrap:wrap;margin:10px 0}body[data-tracery-fullscreen] .tracery-controls{display:flex}.tracery-controls button{min-height:44px;min-width:44px;padding:4px 10px;border:1px solid var(--line);border-radius:8px;background:var(--bg);color:var(--fg);font:inherit;cursor:pointer}.tracery-controls button:disabled{opacity:.55;cursor:default}
        .tracery-status{white-space:pre-wrap;font-size:.9em}.tracery-output{margin:12px 0;padding:10px 12px;border-inline-start:3px solid var(--accent);white-space:pre-wrap;unicode-bidi:plaintext;user-select:text}
        #render-error{padding:12px;margin:0;white-space:pre-wrap;overflow-wrap:anywhere;color:var(--fg)}.tracery-export .tracery-controls{display:none!important}
        </style><script src="$assets/render-controls.js"></script><script src="$assets/tracery-preview-v1.js"></script></head><body><main id="renderer"></main><pre id="render-error" hidden></pre>
        <script>window.__rikkaRenderStatus='loading';(async()=>{try{const data=JSON.parse($data);if(data.error)throw new Error(data.error);
        await rikkaRenderTracery(document.getElementById('renderer'),data);
        }catch(error){window.__rikkaRenderStatus='error';const message=document.getElementById('render-error');message.hidden=false;message.textContent=String(error.message||error)+'\n请切换源码检查原始规则。';}})();</script>
        </body></html>
    """.trimIndent()
}
