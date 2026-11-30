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

class ScientificRendererTest {
    @Test fun `catalog aliases use the same validator in tools and native fences`() = runBlocking {
        assertTrue(RendererCatalog.version >= 12)
        for (spec in scientificRendererSpecs) for (alias in spec.aliases) {
            assertEquals(spec.id, scientificRenderer(alias))
            assertEquals("json", rendererSourceHighlightLanguage(alias))
            val out = createRenderingTools().last().execute(buildJsonObject { put("renderer", alias); put("source", spec.example) })
            val json = Json.parseToJsonElement((out.single() as UIMessagePart.Text).text).jsonObject
            assertEquals("accepted", json["status"]!!.jsonPrimitive.content)
            assertFalse(json["runtime_verified"]!!.jsonPrimitive.boolean)
        }
        assertEquals("json", resolveDiagramLanguage("json", SCIENTIFIC_CHART_EXAMPLE))
        assertFalse(canRenderFinishedJsonFence("astro_series", SCIENTIFIC_CHART_EXAMPLE, true))
        assertEquals("sky_map", resolveDiagramLanguage("sky_map", SKY_MAP_EXAMPLE))
    }

    @Test fun `science fullscreen remains offline and owns image gestures without wallpaper overlay`() {
        val html = buildScientificRendererHtml("sky_map", SKY_MAP_EXAMPLE, darkColorScheme())
        assertTrue(isScientificPreview(html))
        assertFalse(previewSupportsGlobalBackground(html))
        val prepared = prepareFullscreenPreviewHtml(html, true)
        assertTrue(prepared.contains("data-scientific-fullscreen"))
        assertFalse(prepared.contains("rikkahub-fullscreen-preview"))
        assertFalse(prepared.contains("panzoom"))
        assertTrue(html.contains("scientific-gestures-v1.js"))
        assertTrue(html.contains("user-scalable=no"))
        assertTrue(html.contains("connect-src https://rikkahub.local/assets/html/renderers/sky-v1/data/;"))
        assertTrue(html.contains("worker-src https://rikkahub.local/assets/html/renderers/sky-v1/vendor/maplibre-gl-6.4.1/;"))
        assertFalse(html.contains("blob:"))
        assertFalse(html.contains("echarts.min.js"))
    }

    @Test fun `offline sky fixtures include both actual engines and compatible fallback frames`() {
        val dir = File("build/reports/offline-sky").apply { mkdirs() }
        val sky = parseScientificData(SKY_MAP_EXAMPLE)
        val inputs = listOf(
            "celestial" to sky,
            "polar" to JsonObject(sky + mapOf("projection" to JsonPrimitive("orthographic"), "center" to buildJsonObject { put("longitude", 0); put("latitude", 90) })),
            "maplibre" to JsonObject(sky + mapOf("engine" to JsonPrimitive("maplibre"),"projection" to JsonPrimitive("mercator"))),
            "none" to JsonObject(sky + mapOf("basemap" to JsonPrimitive("none"))),
        )
        for ((name,input) in inputs) for (dark in listOf(false,true)) for (scale in listOf(1f,2f)) {
            dir.resolve("$name-${if(dark) "dark" else "light"}-${scale.toInt()}.html").writeText(
                buildScientificRendererHtml("sky_map", input.toString(), if (dark) darkColorScheme() else lightColorScheme(), fontScale=scale))
        }
        for (name in listOf("celestial", "maplibre")) {
            dir.resolve("fullscreen-$name.html").writeText(prepareFullscreenPreviewHtml(
                buildScientificRendererHtml("sky_map", inputs.first { it.first == name }.second.toString(), darkColorScheme())))
        }
        dir.resolve("export-probe.js").writeText(me.rerere.rikkahub.ui.components.webview.WEBVIEW_EXPORT_PROBE)
    }

    @Test fun `production HTML fixtures cover charts sky projections themes and source fallback`() {
        val dir = File("build/reports/scientific-renderers").apply { mkdirs() }
        val horizontal = """{"system":"horizontal","frame":"topocentric","longitudeUnit":"deg","observer":{"latitudeDeg":30,"longitudeDeg":120,"elevationM":10},"time":{"format":"ISO8601","scale":"UTC","referencePosition":"TOPOCENTER","value":"2026-11-29T00:00:00Z"},"refraction":"none"}"""
        val sky = parseScientificData(SKY_MAP_EXAMPLE)
        val horizontalSky = JsonObject(sky + mapOf("coordinates" to Json.parseToJsonElement(horizontal), "stars" to buildJsonArray {
            add(buildJsonObject { put("id", "a");put("label", "天顶");put("longitude", 0);put("latitude", 90) })
            add(buildJsonObject { put("id", "b");put("label", "东地平线");put("longitude", 90);put("latitude", 0) })
            add(buildJsonObject { put("id", "c");put("label", "地平线下");put("longitude", 180);put("latitude", -30) })
        }))
        val polar = JsonObject(sky + mapOf("projection" to JsonPrimitive("orthographic"),"center" to buildJsonObject { put("longitude", 0);put("latitude", 90) }, "stars" to buildJsonArray {
            add(buildJsonObject {put("id", "a");put("label", "北极示意");put("longitude", 0);put("latitude", 90)})
            add(buildJsonObject {put("id", "b");put("label", "背面示意");put("longitude", 0);put("latitude", -45)})
            add(buildJsonObject {put("id", "c");put("label", "中纬度示意");put("longitude", 12);put("latitude", 30)})
        }))
        val c = parseScientificData(SCIENTIFIC_CHART_EXAMPLE)
        val spectra = JsonObject(c + mapOf("xAxis" to buildJsonObject { put("label", "波长");put("quantity", "length");put("unit", "nm") },
            "yAxis" to buildJsonObject { put("label", "光谱通量密度");put("quantity", "spectral_flux_density");put("unit", "mJy");put("scale", "log") },
            "series" to buildJsonArray { add(buildJsonObject { put("id", "s");put("label", "光谱示意");put("mode", "scatter");put("points", buildJsonArray {
                add(buildJsonObject { put("x", 500);put("y", 2);put("xError",buildJsonObject {put("minus",5);put("plus",8);put("kind","standard")}) })
                add(buildJsonObject { put("x", 600);put("y", 4);put("yError",buildJsonObject {put("minus",1);put("plus",2);put("kind","interval");put("confidence",.95)}) })
                add(buildJsonObject { put("x",700);put("y",1);put("limit","upper") })
            }) }) }))
        val escaped = SCIENTIFIC_CHART_EXAMPLE.replace("光变曲线 · 示例数据", "<img src=https://evil.invalid/x onerror=alert(1)> & 示例")
        val stressChart = JsonObject(c + ("series" to buildJsonArray { add(buildJsonObject {
            put("id", "dense");put("label", "1500 点");put("mode", "line");put("points", buildJsonArray {
                repeat(1500) { i -> add(buildJsonObject {put("x",60000.0+i/100.0);put("y",10.0+kotlin.math.sin(i/30.0));
                    if(i%20==0)put("yError",buildJsonObject {put("minus",.1);put("plus",.2);put("kind","standard")}) }) }
            })
        }) }))
        val stressSky = JsonObject(sky + mapOf("stars" to buildJsonArray { repeat(512) { i -> add(buildJsonObject {
            put("id", "p$i");put("label", "点 $i");put("longitude",(i*0.61803398875)%24);put("latitude",-85+(i%170));
        }) } }, "lines" to JsonArray(emptyList())))
        val cases = listOf(Triple("chart", "scientific_chart", SCIENTIFIC_CHART_EXAMPLE),Triple("spectrum", "scientific_chart", spectra.toString()),
            Triple("sky", "sky_map", SKY_MAP_EXAMPLE),Triple("seam", "sky_map", SKY_MAP_EXAMPLE.replace("\"center\":{\"longitude\":0", "\"center\":{\"longitude\":12")),
            Triple("polar", "sky_map", polar.toString()),Triple("horizontal", "sky_map",horizontalSky.toString()),
            Triple("literal", "scientific_chart", escaped),Triple("invalid", "scientific_chart", "{}"),
            Triple("dense-chart", "scientific_chart", stressChart.toString()),Triple("dense-sky", "sky_map", stressSky.toString()))
        for (dark in listOf(false,true)) for (scale in listOf(1f,2f)) for ((name,id,source) in cases) {
            val colors = if (dark) darkColorScheme() else lightColorScheme()
            val html = buildScientificRendererHtml(id, source, colors, fontScale=scale)
            dir.resolve("$name-${if(dark) "dark" else "light"}-${scale.toInt()}.html").writeText(html)
        }
        dir.resolve("fullscreen.html").writeText(prepareFullscreenPreviewHtml(buildScientificRendererHtml("sky_map", SKY_MAP_EXAMPLE, darkColorScheme())))
        dir.resolve("fullscreen-chart.html").writeText(prepareFullscreenPreviewHtml(buildScientificRendererHtml("scientific_chart", SCIENTIFIC_CHART_EXAMPLE, darkColorScheme())))
        dir.resolve("export-probe.js").writeText(me.rerere.rikkahub.ui.components.webview.WEBVIEW_EXPORT_PROBE)
    }
}
