package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.pages.webview.prepareFullscreenPreviewHtml
import me.rerere.rikkahub.ui.pages.webview.previewUsesNativeZoom
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RendererInteractionTest {
    @Test fun `static SVG and chart cameras have one zoom owner while plain HTML remains selectable`() {
        assertFalse(previewUsesNativeZoom(buildCodePreviewHtml("<svg viewBox='0 0 10 10'><circle r='4'/></svg>", "svg")))
        assertFalse(previewUsesNativeZoom(buildCodePreviewHtml("<p>Caption</p><svg viewBox='0 0 10 10'/>", "html")))
        assertTrue(previewUsesNativeZoom(buildCodePreviewHtml("<p>Readable text</p>", "html")))
        assertTrue(previewUsesNativeZoom(buildTerminalPreviewHtml("transcript")))
        assertFalse(previewUsesNativeZoom(buildScientificRendererHtml("sky_map", SKY_MAP_EXAMPLE, lightColorScheme())))
    }
    @Test fun `every registered renderer has an explicit interaction route and production fixture`() {
        val native = setOf("markdown", "latex", "code", "diff")
        val directory = File("build/reports/renderer-interactions").apply { mkdirs() }
        val catalog = buildJsonArray {
            for (spec in RendererCatalog.entries) {
                val route = when {
                    spec.id in native -> "compose"
                    spec.id in setOf("annotated_text", "inline_font") -> "prose"
                    else -> "webview"
                }
                add(buildJsonObject { put("id", spec.id); put("route", route); put("aliases", JsonArray(spec.aliases.map(::JsonPrimitive))) })
                if (route == "compose") continue
                for (dark in listOf(false, true)) {
                    val colors = if (dark) darkColorScheme() else lightColorScheme()
                    val source = if (spec.id == "echarts") JsonObject(
                        Json.parseToJsonElement(spec.example).jsonObject + ("toolbox" to buildJsonObject {
                            putJsonObject("feature") { putJsonObject("restore") {} }
                        })
                    ).toString() else spec.example
                    val html = when {
                        spec.id in entertainmentRendererIds -> buildEntertainmentRendererHtml(spec.id,spec.example,colors)
                        spec.id == "tracery" -> buildTraceryRendererHtml(spec.example, colors)
                        spec.id in scientificRendererIds -> buildScientificRendererHtml(spec.id, spec.example, colors)
                        spec.id in linguisticRendererIds -> buildLinguisticRendererHtml(spec.id, spec.example, colors, "Rendering failed")
                        spec.id in setOf("math_plot", "sigil", "pattern") -> buildGeometryPreviewHtml(spec.id, spec.example, dark)
                        spec.id == "terminal" -> buildTerminalPreviewHtml(spec.example, dark)
                        spec.id == "mermaid" -> buildMermaidHtml(spec.example, colors)
                        spec.id in setOf("svg", "html") -> buildCodePreviewHtml(spec.example, spec.id)
                        spec.id in setOf("annotated_text", "inline_font") -> buildAcademicProsePage(Jsoup.parseBodyFragment(spec.example).body().childNodes(), LinguisticRenderingSettings(), true, colors)
                        else -> buildInteractiveRendererHtml(requireNotNull(InteractiveCodeRenderer.fromLanguage(spec.id)), source, colors)
                    }
                    val stem = spec.id + if (dark) "-dark" else "-light"
                    directory.resolve("$stem-inline.html").writeText(html)
                    if (route != "prose") directory.resolve("$stem-full.html").writeText(prepareFullscreenPreviewHtml(html))
                }
            }
        }
        assertEquals(RendererCatalog.entries.map { it.id }.toSet(), catalog.map { it.jsonObject["id"]!!.jsonPrimitive.content }.toSet())
        assertEquals(4, catalog.count { it.jsonObject["route"]!!.jsonPrimitive.content == "compose" })
        directory.resolve("catalog.json").writeText(catalog.toString())
        val charts = mapOf(
            "echarts-controls" to (InteractiveCodeRenderer.ECHARTS to """{"tooltip":{"trigger":"axis"},"legend":{"data":["One","Two"]},"xAxis":{"data":["A","B","C"]},"yAxis":{},"dataZoom":[{"type":"slider"}],"series":[{"name":"One","type":"bar","data":[1,3,2]},{"name":"Two","type":"bar","data":[2,1,3]}]}"""),
            "vega-selection" to (InteractiveCodeRenderer.VEGA to """{"data":{"values":[{"category":"A","count":2},{"category":"B","count":4}]},"params":[{"name":"chosen","select":{"type":"point","fields":["category"]}}],"mark":{"type":"bar","tooltip":true},"encoding":{"x":{"field":"category","type":"nominal"},"y":{"field":"count","type":"quantitative"},"color":{"condition":{"param":"chosen","value":"#dc2626"},"value":"#888888"}}}"""),
        )
        for ((name, pair) in charts) directory.resolve("$name.html").writeText(prepareFullscreenPreviewHtml(
            buildInteractiveRendererHtml(pair.first, pair.second, lightColorScheme())))
    }

    @Test fun `native data interactions are retained in fullscreen and never request external scripts`() {
        for (renderer in listOf(InteractiveCodeRenderer.ECHARTS, InteractiveCodeRenderer.VEGA, InteractiveCodeRenderer.LEAFLET)) {
            val spec = RendererCatalog.entries.first { renderer in listOf(InteractiveCodeRenderer.fromLanguage(it.id)) }
            val html = prepareFullscreenPreviewHtml(buildInteractiveRendererHtml(renderer, spec.example, lightColorScheme()))
            assertTrue(html.contains("root.dataset.rikkaInteraction = 'native'"))
            assertTrue(html.contains("window.rikkaResetPan"))
            assertTrue(Jsoup.parse(html).select("script[src]").all { it.attr("src").startsWith("https://rikkahub.local/assets/") })
        }
    }
}
