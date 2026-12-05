package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.createRenderingTools
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.pages.webview.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TraceryRendererTest {
    @Test fun `tool aliases and explicit fences share the same structural validator`() = runBlocking {
        val tools=createRenderingTools()
        assertTrue(RendererCatalog.version >= 13)
        assertEquals("tracery", RendererCatalog.find("tracery")?.id)
        for (alias in traceryAliases) {
            assertTrue(isTraceryRenderer(alias));assertEquals("json",rendererSourceHighlightLanguage(alias))
            val output=tools.last().execute(buildJsonObject { put("renderer",alias);put("source",TRACERY_EXAMPLE) })
            val json=Json.parseToJsonElement((output.single() as UIMessagePart.Text).text).jsonObject
            assertEquals("accepted",json["status"]!!.jsonPrimitive.content)
            assertFalse(json["runtime_verified"]!!.jsonPrimitive.boolean)
        }
        assertEquals("json",resolveDiagramLanguage("json",TRACERY_EXAMPLE))
        val rejected=tools.last().execute(buildJsonObject { put("renderer","tracery");put("source","function story(){}") })
        assertEquals("error",Json.parseToJsonElement((rejected.single() as UIMessagePart.Text).text).jsonObject["status"]!!.jsonPrimitive.content)
    }

    @Test fun `fullscreen uses the same offline generation page without global pan or wallpaper injection`() {
        val html=buildTraceryRendererHtml(TRACERY_EXAMPLE,darkColorScheme())
        assertTrue(isTraceryPreview(html));assertFalse(previewSupportsGlobalBackground(html))
        assertTrue(html.contains("connect-src 'none'"));assertFalse(html.contains("blob:"))
        val fullscreen=prepareFullscreenPreviewHtml(html,true)
        assertTrue(fullscreen.contains("data-tracery-fullscreen"));assertFalse(fullscreen.contains("panzoom"))
        assertFalse(fullscreen.contains("rikkahub-fullscreen-preview-style"))
    }

    @Test fun `production fixtures cover creativity literal output recursive failure and two themes`() {
        val dir=File("build/reports/tracery-renderers").apply { mkdirs() }
        fun grammar(text: String)=buildJsonObject { put("origin",text) }.toString()
        val cases=listOf(
            "story" to TRACERY_EXAMPLE,
            "english" to """{"origin":"#animal.a.capitalize# / #animal.s# / #verb.ed#","animal":"fox","verb":"dance"}""",
            "poem" to """{"origin":"#时刻#，#花#。\n#风#。","时刻":["日暮","清晨"],"花":["桃花寄来一封信","海棠落在窗前"],"风":["远山仍在梦里","纸船驶向月色"]}""",
            "literal" to grammar("<script>window.__traceryInjected=true</script> <img src=https://external.invalid/x> https://external.invalid/ & \"字\" 😀 /ɪ/"),
            "wide" to grammar("长词LongWordαβ😀".repeat(180)),
            "recursive" to grammar("#origin#"),
            "modifier" to """{"origin":"#x.replace(a,b)#","x":"a"}""",
            "invalid" to "{}",
        )
        for ((name,source) in cases) for (dark in listOf(false,true)) for (scale in listOf(1f,2f))
            dir.resolve("$name-${if(dark) "dark" else "light"}-${scale.toInt()}.html").writeText(
                buildTraceryRendererHtml(source,if(dark)darkColorScheme()else lightColorScheme(),scale))
        dir.resolve("fullscreen.html").writeText(prepareFullscreenPreviewHtml(buildTraceryRendererHtml(TRACERY_EXAMPLE,darkColorScheme())))
        dir.resolve("export-probe.js").writeText(me.rerere.rikkahub.ui.components.webview.WEBVIEW_EXPORT_PROBE)
    }
}
