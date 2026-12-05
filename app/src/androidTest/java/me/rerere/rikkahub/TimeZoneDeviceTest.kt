package me.rerere.rikkahub

import android.os.SystemClock
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.ai.tools.EntertainmentRuntime
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.context.LocalSettings
import org.json.JSONObject
import org.json.JSONArray
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.*
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

class TimeZoneDeviceTest {
    @get:Rule val compose=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val output get()=File(context.filesDir,"timezones").apply {mkdirs()}
    private val sample="""{"version":1,"localTime":"2026-12-05T12:00","timeZone":"America/Havana","latitude":23.11,"longitude":-82.37,"houses":"whole_sign"}"""

    @Test fun realDeviceRulesCoverAllBundledZonesAndPreserveExplicitDisambiguation() {
        check(context.packageName.endsWith(".entertainmentqa"))
        val start=SystemClock.elapsedRealtime()
        // AAPT strips .gz suffixes and inflates gzip-named assets while packaging.
        val oracle=instrumentation.context.assets.open("timezones/oracle.json").bufferedReader(Charsets.UTF_8).use {Json.parseToJsonElement(it.readText()).jsonObject}
        val seen=mutableSetOf<String>()
        for(row in oracle["cases"]!!.jsonArray){
            val c=row.jsonArray;val zone=c[0].jsonPrimitive.content;seen+=zone
            val utc=Instant.ofEpochSecond(c[1].jsonPrimitive.long);val offset=ZoneOffset.ofTotalSeconds(c[2].jsonPrimitive.int)
            assertEquals("$zone $utc",offset,BundledTimeZones.offsetAt(utc,zone))
            val local=LocalDateTime.parse(c[3].jsonPrimitive.content)
            if(local.year in 1900..2100) {
                assertTrue(offset in BundledTimeZones.validOffsets(local,zone))
                assertEquals(utc,BundledTimeZones.resolve(local,zone,offset).instant)
            }
        }
        assertEquals(BundledTimeZones.availableZoneIds(),seen)
        fun offsets(t:String,z:String)=BundledTimeZones.validOffsets(LocalDateTime.parse(t),z).map {it.id}
        assertTrue(offsets("2026-03-08T02:30","America/New_York").isEmpty())
        assertEquals(listOf("-04:00","-05:00"),offsets("2026-11-01T01:30","America/New_York"))
        assertEquals(listOf("+11:00","+10:30"),offsets("2026-04-05T01:45","Australia/Lord_Howe"))
        assertTrue(offsets("2011-12-30T12:00","Pacific/Apia").isEmpty())
        assertEquals(listOf("+05:41:16"),offsets("1900-01-01T12:00","Asia/Kathmandu"))
        val before=TimeZone.getDefault()
        try {for(default in listOf("UTC","Asia/Shanghai","America/New_York")) {
            TimeZone.setDefault(TimeZone.getTimeZone(default))
            assertEquals("2026-12-05T16:00:00Z",compileEntertainmentSpec("astrology",sample)["time"]!!.jsonObject["utc"]!!.jsonPrimitive.content)
        }}finally {TimeZone.setDefault(before)}
        val comparisons=JSONArray()
        for(zone in listOf("America/Havana","America/Vancouver","America/Edmonton","America/Winnipeg","Africa/Casablanca","Asia/Shanghai")){
            val local=LocalDateTime.parse("2026-12-05T12:00")
            val fixed=BundledTimeZones.resolve(local,zone)
            val platform=local.atZone(ZoneId.of(zone))
            comparisons.put(JSONObject().put("zone",zone).put("local",local.toString()).put("bundledUtc",fixed.instant.toString())
                .put("platformUtc",platform.toInstant().toString()).put("platformIcuTzdb",android.icu.util.TimeZone.getTZDataVersion())
                .put("differenceSeconds",platform.toEpochSecond()-fixed.instant.epochSecond))
        }
        val baziA=compileEntertainmentSpec("bazi","""{"version":1,"localTime":"2026-12-05T12:00","timeZone":"America/Havana"}""")
        val baziB=compileEntertainmentSpec("bazi","""{"version":1,"localTime":"2026-12-05T16:00","timeZone":"UTC"}""")
        assertEquals(BaziCalculator.calculate(baziA),BaziCalculator.calculate(baziB))
        val memory=android.os.Debug.MemoryInfo().also {android.os.Debug.getMemoryInfo(it)}
        output.resolve("rules.json").writeText(JSONObject().put("version",BundledTimeZones.version).put("zoneCount",seen.size)
            .put("oracleCases",oracle["cases"]!!.jsonArray.size).put("elapsedMs",SystemClock.elapsedRealtime()-start)
            .put("processPssKiB",memory.totalPss).put("defaultTimeZoneRestored",TimeZone.getDefault().id==before.id).put("comparisons",comparisons).toString(2))
    }

    @Test fun correctedUtcDrivesNativeCalculatorAndActualOfflinePreview()=runBlocking {
        var host:ComponentActivity?=null
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${context.packageName}/me.rerere.rikkahub.FontFoundationQaActivity")).use {it.readBytes()}
        val deadline=SystemClock.elapsedRealtime()+15000
        while(host==null&&SystemClock.elapsedRealtime()<deadline){instrumentation.runOnMainSync {
            host=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<ComponentActivity>().firstOrNull()
        };Thread.sleep(50)}
        val activity=requireNotNull(host)
        fun js(view:WebView,code:String):String {val latch=CountDownLatch(1);var result="null"
            instrumentation.runOnMainSync {view.evaluateJavascript(code){result=it;latch.countDown()}}
            check(latch.await(5,TimeUnit.SECONDS));return result}
        try {
            val input=compileEntertainmentSpec("astrology",sample)
            val native=EntertainmentRuntime(context).calculate(input)
            val html=buildEntertainmentRendererHtml("astrology",sample,darkColorScheme())
            var web:WebView?=null
            compose.runOnUiThread {activity.setContent {CompositionLocalProvider(LocalSettings provides Settings()) {
                MaterialTheme(colorScheme=darkColorScheme()) {Surface(Modifier.fillMaxSize()) {Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text("IANA 2026f · America/Havana 12:00 → UTC 16:00");EntertainmentCodePreview(html,onViewCreated={web=it})
                }}}
            }}}
            compose.waitUntil(15000){web!=null}
            val view=requireNotNull(web)
            compose.waitUntil(15000){js(view,"window.__rikkaRenderStatus")=="\"ready\""}
            val browser=Json.parseToJsonElement(Json.parseToJsonElement(js(view,"JSON.stringify(window.__rikkaRenderResult)")).jsonPrimitive.content).jsonObject
            val nativePlanets=native["planets"]!!.jsonArray;val browserPlanets=browser["planets"]!!.jsonArray
            assertEquals(nativePlanets.size,browserPlanets.size)
            nativePlanets.indices.forEach { i ->
                assertEquals(nativePlanets[i].jsonObject["id"],browserPlanets[i].jsonObject["id"])
                assertEquals(nativePlanets[i].jsonObject["longitude"]!!.jsonPrimitive.double,browserPlanets[i].jsonObject["longitude"]!!.jsonPrimitive.double,1e-8)
            }
            js(view,"document.querySelectorAll('details').forEach(x=>x.open=false);document.querySelector('details:last-child').open=true;true")
            val text=Json.parseToJsonElement(js(view,"document.querySelector('details:last-child').textContent")).jsonPrimitive.content
            assertTrue(text.contains("2026f")&&text.contains("2026-12-05T16:00:00Z"))
            Thread.sleep(250)
            val bitmap=instrumentation.uiAutomation.takeScreenshot()!!
            try {output.resolve("havana-corrected.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}}finally{bitmap.recycle()}
            output.resolve("corrected-chart.json").writeText(buildJsonObject {put("time",input["time"]!!);put("result",native)}.toString())
        }finally{instrumentation.runOnMainSync {activity.finish()}}
    }
}
