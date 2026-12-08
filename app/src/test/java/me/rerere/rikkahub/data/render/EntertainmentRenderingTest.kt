package me.rerere.rikkahub.data.render

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.tyme.eightchar.ChildLimit
import com.tyme.lunar.LunarHour
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.ui.components.richtext.buildEntertainmentRendererHtml
import me.rerere.rikkahub.ui.pages.webview.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors

class EntertainmentRenderingTest {
    private fun spec(source:String=BAZI_EXAMPLE)=compileEntertainmentSpec("bazi",source)
    private fun pillars(input:JsonObject)=BaziCalculator.calculate(input).getValue("pillars").jsonArray.map { it.jsonObject.getValue("value").jsonPrimitive.content }
    private fun reject(source:String,kind:String="bazi") { assertTrue(source,runCatching { compileEntertainmentSpec(kind,source) }.isFailure) }

    @Test fun `all examples are discoverable and strictly typed`() {
        entertainmentRendererSpecs.forEach { s -> assertEquals(s.id,RendererCatalog.find(s.id)?.id);assertEquals(s.id,compileEntertainmentSpec(s.id,s.example)["kind"]!!.jsonPrimitive.content) }
        reject(BAZI_EXAMPLE.replace("2000-02-29","2023-02-29"))
        reject(BAZI_EXAMPLE.replace("\"version\":1","\"version\":\"1\""))
        reject(BAZI_EXAMPLE.replace("\"decadeCount\":8","\"decadeCount\":11"))
        reject(BAZI_EXAMPLE.replace("\"gender\":\"woman\",",""))
        reject(BAZI_EXAMPLE.replace("\"annualCount\":5","\"annualCount\":0"))
        reject(BAZI_EXAMPLE.replace("\"annualStart\":2026","\"annualStart\":2100"))
        reject(BAZI_EXAMPLE.replace("\"annualCount\":5","\"annualCount\":5,\"pillars\":[]"))
        reject("{".repeat(10))
        reject(BAZI_EXAMPLE+" ".repeat(4096))
        reject(ZODIAC_EXAMPLE.replace("pisces","unknown"),"zodiac_daily")
        reject(ZODIAC_EXAMPLE.replace("2026-12-05","2026-02-30"),"zodiac_daily")
        reject(ASTROLOGY_EXAMPLE.replace("31.23","91"),"astrology")
        reject(ASTROLOGY_EXAMPLE.replace("\"longitude\":121.47,",""),"astrology")
        reject(ASTROLOGY_EXAMPLE.replace("whole_sign","placidus"),"astrology")
    }
    @Test fun `DST gaps reject and overlaps require matching explicit offset`() {
        fun time(t:String,offset:String="")="""{"version":1,"localTime":"$t","timeZone":"America/New_York"$offset}"""
        reject(time("2024-03-10T02:30"))
        reject(time("2024-11-03T01:30"))
        val early=spec(time("2024-11-03T01:30",",\"offset\":\"-04:00\""))["time"]!!.jsonObject
        val late=spec(time("2024-11-03T01:30",",\"offset\":\"-05:00\""))["time"]!!.jsonObject
        assertEquals("2024-11-03T05:30:00Z",early["utc"]!!.jsonPrimitive.content)
        assertEquals("2024-11-03T06:30:00Z",late["utc"]!!.jsonPrimitive.content)
        reject(time("2024-11-03T01:30",",\"offset\":\"+08:00\""))
    }
    @Test fun `same instant in different zones has identical fixed UTC08 pillars`() {
        val a=spec("""{"version":1,"localTime":"2024-01-01T00:00","timeZone":"+08:00"}""")
        val b=spec("""{"version":1,"localTime":"2023-12-31T16:00","timeZone":"UTC"}""")
        assertEquals(pillars(a),pillars(b))
    }
    @Test fun `boundary policies are isolated and original providers restored across concurrent calls`() {
        val beforeP=LunarHour.provider;val beforeC=ChildLimit.provider
        val a=spec("""{"version":1,"localTime":"2023-01-22T23:30","timeZone":"+08:00","dayBoundary":"zi23"}""")
        val b=JsonObject(a+("dayBoundary" to JsonPrimitive("midnight")))
        val expectedA=pillars(a);val expectedB=pillars(b);assertNotEquals(expectedA[2],expectedB[2])
        val pool=Executors.newFixedThreadPool(4)
        try { (0..31).map { i -> pool.submit<List<String>> { pillars(if(i%2==0) a else b) } }.forEachIndexed { i,f -> assertEquals(if(i%2==0) expectedA else expectedB,f.get()) } }
        finally { pool.shutdownNow() }
        assertSame(beforeP,LunarHour.provider);assertSame(beforeC,ChildLimit.provider)
    }
    @Test fun `bazi details and bounded timeline are materialized JSON not inferred strength`() {
        val result=BaziCalculator.calculate(spec())
        assertEquals(4,result["pillars"]!!.jsonArray.size)
        assertEquals(8,result["decades"]!!.jsonArray.size)
        assertEquals(5,result["annual"]!!.jsonArray.size)
        assertTrue(result["pillars"]!!.jsonArray.all { it.jsonObject["hidden"]!!.jsonArray.isNotEmpty() })
        assertEquals(setOf("明干","地支本气","藏干项数"),result["elements"]!!.jsonObject.keys)
        val noTimeline=BaziCalculator.calculate(spec("""{"version":1,"localTime":"2000-02-29T12:00","timeZone":"+08:00"}"""))
        assertFalse("onset" in noTimeline);assertFalse("decades" in noTimeline)
    }
    @Test fun `model calculation tool obeys assistant gates and passes normalized current request`() = runBlocking {
        var calls=0
        val tools=emptyList<me.rerere.ai.core.Tool>().withEntertainmentTool(true,setOf("bazi")) { calls++;BaziCalculator.calculate(it) }
        fun input(kind:String)=buildJsonObject {put("renderer",kind);put("source",BAZI_EXAMPLE)}
        val good=Json.parseToJsonElement((tools.single().execute(input("bazi")).single() as UIMessagePart.Text).text).jsonObject
        assertEquals("calculated",good["status"]!!.jsonPrimitive.content);assertEquals(1,calls)
        val bad=Json.parseToJsonElement((tools.single().execute(input("astrology")).single() as UIMessagePart.Text).text).jsonObject
        assertEquals("error",bad["status"]!!.jsonPrimitive.content);assertEquals(1,calls)
        assertTrue(emptyList<me.rerere.ai.core.Tool>().withEntertainmentTool(true,emptySet()) { error("disabled") }.isEmpty())
    }
    @Test fun `renderer and assistant settings have separate serializable gates`() = runBlocking {
        val assistant=Assistant(entertainmentTools=EntertainmentToolSettings(bazi=false))
        assertEquals(setOf("astrology","zodiac_daily"),assistant.entertainmentTools.enabledKinds())
        val settings=Json.decodeFromString<EntertainmentToolSettings>("{}")
        assertEquals(entertainmentRendererIds,settings.enabledKinds())
        val query=createRenderingTools(entertainmentEnabled=false).first { it.name==LIST_RENDERERS_TOOL_NAME }
        val result=Json.parseToJsonElement((query.execute(buildJsonObject {put("renderer","bazi")}).single() as UIMessagePart.Text).text).jsonObject
        assertFalse(result["renderers"]!!.jsonArray.single().jsonObject["enabled"]!!.jsonPrimitive.boolean)
        val manifest=entertainmentManifest(setOf("bazi"))
        val libs=manifest["libraries"]!!.jsonArray.map {it.jsonObject}
        assertTrue(libs.single {it["id"]!!.jsonPrimitive.content=="bazi"}.containsKey("parameters"))
        assertFalse(libs.single {it["id"]!!.jsonPrimitive.content=="astrology"}.containsKey("parameters"))
    }
    @Test fun `production HTML fixtures cover themes scale source escaping fullscreen and network policy`() {
        val out=File("build/entertainment-fixtures").apply {mkdirs()}
        for(dark in listOf(false,true)) for(scale in listOf(1f,1.4f)) for(s in entertainmentRendererSpecs) {
            val html=buildEntertainmentRendererHtml(s.id,s.example,if(dark) darkColorScheme() else lightColorScheme(),scale)
            assertTrue(html.contains("connect-src 'none'"));assertTrue(isEntertainmentPreview(html))
            assertFalse(previewSupportsGlobalBackground(html))
            assertEquals(s.id!="astrology",previewUsesNativeZoom(html))
            assertTrue(prepareFullscreenPreviewHtml(html).contains("data-scientific-fullscreen"))
            File(out,"${s.id}-$dark-$scale.html").writeText(html)
            if(s.id=="bazi") File(out,"bazi-compare-$dark-$scale.html").writeText(
                buildEntertainmentRendererHtml("bazi",s.example.replace("\"version\":1","\"version\":1,\"compareOnset\":true"),if(dark) darkColorScheme() else lightColorScheme(),scale))
        }
        val escaped=buildEntertainmentRendererHtml("zodiac_daily",ZODIAC_EXAMPLE.replace("\"version\":1","\"title\":\"</script><img src=x>\",\"version\":1"),lightColorScheme())
        assertFalse(escaped.contains("</script><img src=x>"))
    }
}
