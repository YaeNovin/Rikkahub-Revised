package me.rerere.rikkahub

import android.annotation.SuppressLint
import android.os.SystemClock
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.components.webview.WebViewLocalAssets
import me.rerere.rikkahub.ui.context.*
import me.rerere.rikkahub.ui.pages.assistant.detail.AssistantLocalToolPage
import me.rerere.rikkahub.ui.pages.webview.prepareFullscreenPreviewHtml
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.koin.android.ext.android.get
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class EntertainmentDeviceTest {
    @get:Rule val compose=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private lateinit var host:ComponentActivity
    private val out get()=File(context.filesDir,"entertainment").apply {mkdirs()}
    @Before fun launch() {
        check(context.packageName.endsWith(".entertainmentqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${context.packageName}/me.rerere.rikkahub.FontFoundationQaActivity")).use {it.readBytes()}
        val deadline=SystemClock.elapsedRealtime()+15000
        while(!::host.isInitialized && SystemClock.elapsedRealtime()<deadline) {
            instrumentation.runOnMainSync { androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<ComponentActivity>().firstOrNull()?.let {host=it} }
            Thread.sleep(100)
        };check(::host.isInitialized)
    }
    @After fun close(){if(::host.isInitialized)instrumentation.runOnMainSync {host.finish()}}
    private fun js(view:WebView,source:String):String {
        val latch=CountDownLatch(1);var result="null"
        instrumentation.runOnMainSync {view.evaluateJavascript(source){result=it;latch.countDown()}}
        check(latch.await(5,TimeUnit.SECONDS));return result
    }
    private fun ready(view:WebView) {
        val deadline=SystemClock.elapsedRealtime()+20000
        while(SystemClock.elapsedRealtime()<deadline) {
            val status=js(view,"window.__rikkaRenderStatus")
            if(status=="\"ready\""){Thread.sleep(150);return}
            if(status=="\"error\"")error(js(view,"document.getElementById('render-error').textContent"))
            Thread.sleep(100)
        };error("Renderer did not become ready")
    }
    private fun capture(name:String) {
        val b=requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {out.resolve("$name.png").outputStream().use {b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}} finally{b.recycle()}
    }

    @Test fun nativeAndQuickJsCalculatorsUseRealBundledLibraries()= runBlocking {
        val runtime=EntertainmentRuntime(context);val results=JSONArray()
        for(s in entertainmentRendererSpecs){
            val input=compileEntertainmentSpec(s.id,s.example);val start=SystemClock.elapsedRealtime()
            val result=runtime.calculate(input)
            val firstMs=SystemClock.elapsedRealtime()-start
            assertEquals(result,runtime.calculate(input))
            if(s.id=="astrology")assertEquals(10,result["planets"]!!.jsonArray.size)
            if(s.id=="bazi")assertEquals(8,result["decades"]!!.jsonArray.size)
            results.put(JSONObject().put("kind",s.id).put("first_ms",firstMs).put("result",JSONObject(result.toString())))
        }
        val known=compileEntertainmentSpec("bazi","""{"version":1,"localTime":"1986-05-29T12:00","timeZone":"+08:00"}""")
        val pillars=runtime.calculate(known)["pillars"]!!.jsonArray.map {it.jsonObject["value"]!!.jsonPrimitive.content}
        assertEquals(listOf("丙寅","癸巳","癸酉","戊午"),pillars)
        out.resolve("native-calculations.json").writeText(results.toString(2))
    }

    @Test fun assistantSwitchesPersistAndGateEachCalculator()=runBlocking {
        val store:SettingsStore=host.get();val original=withTimeout(15000){store.settingsFlow.first {!it.init}}
        val fixture=Assistant(name="Synthetic entertainment QA",localTools=emptyList())
        try{
            store.update {it.copy(assistants=it.assistants+fixture)}
            compose.runOnUiThread {host.setContent {
                val settings by store.settingsFlow.collectAsState()
                val nav=remember {Navigator(mutableListOf(Screen.AssistantLocalTool(fixture.id.toString())))}
                val toaster=com.dokar.sonner.rememberToasterState()
                CompositionLocalProvider(LocalSettings provides settings,LocalNavController provides nav,LocalToaster provides toaster) {
                    MaterialTheme(colorScheme=darkColorScheme()) {Surface(Modifier.fillMaxSize()) {AssistantLocalToolPage(fixture.id.toString())}}
                }
            }}
            for(kind in entertainmentRendererIds){
                val toggle=compose.onNodeWithTag("entertainment-tool-$kind")
                toggle.performScrollTo().assertIsOn().performClick()
                compose.waitUntil(10000){kind !in store.settingsFlow.value.assistants.single {it.id==fixture.id}.entertainmentTools.enabledKinds()}
                compose.waitUntil(10000){toggle.fetchSemanticsNode().config[SemanticsProperties.ToggleableState]==ToggleableState.Off}
                val persisted=withTimeout(10000){store.settingsFlowRaw.first {it.assistants.any {a->a.id==fixture.id&&kind !in a.entertainmentTools.enabledKinds()}}}
                val current=persisted.assistants.single {it.id==fixture.id}
                compose.waitUntil(10000){store.settingsFlow.value.assistants.single {it.id==fixture.id}.entertainmentTools==current.entertainmentTools}
                val tools=emptyList<me.rerere.ai.core.Tool>().withRenderingTools(true)
                    .withEntertainmentTool(true,current.entertainmentTools.enabledKinds()){error("Discovery must not calculate")}
                    .withSessionCapabilitiesTool(current)
                val manifest=Json.parseToJsonElement((tools.single {it.name==ENTERTAINMENT_CAPABILITIES_TOOL_NAME}
                    .execute(buildJsonObject {}).single() as me.rerere.ai.ui.UIMessagePart.Text).text).jsonObject
                val entry=manifest["calculators"]!!.jsonObject["libraries"]!!.jsonArray.map {it.jsonObject}.single {it["id"]!!.jsonPrimitive.content==kind}
                assertFalse(entry["enabled"]!!.jsonPrimitive.boolean);assertFalse("parameters" in entry)
                toggle.assertIsOff();toggle.performClick()
                compose.waitUntil(10000){toggle.fetchSemanticsNode().config[SemanticsProperties.ToggleableState]==ToggleableState.On}
                withTimeout(10000){store.settingsFlowRaw.first {it.assistants.any {a->a.id==fixture.id&&kind in a.entertainmentTools.enabledKinds()}}}
                toggle.assertIsOn()
            }
            val restored=withTimeout(10000){store.settingsFlowRaw.first {it.assistants.any {a->a.id==fixture.id&&a.entertainmentTools.enabledKinds()==entertainmentRendererIds}}}
            assertEquals(entertainmentRendererIds,restored.assistants.single {it.id==fixture.id}.entertainmentTools.enabledKinds())
            capture("assistant-settings-dark")
        }finally{store.update {it.copy(assistants=original.assistants)}}
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun actualInlineCardsAndFullscreenAreOfflineReadableAndInteractive() {
        val results=JSONArray();val runtime=EntertainmentRuntime(context)
        for(dark in listOf(false,true))for(scale in listOf(1f,1.4f))for(s in entertainmentRendererSpecs){
            val html=buildEntertainmentRendererHtml(s.id,s.example,if(dark)darkColorScheme() else lightColorScheme(),scale)
            lateinit var view:WebView
            var created=false
            compose.runOnUiThread {host.setContent {
                CompositionLocalProvider(LocalSettings provides Settings()) {MaterialTheme {
                    Surface(Modifier.fillMaxSize()) {Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Text("Synthetic · ${s.id}");key(s.id,dark,scale){EntertainmentCodePreview(html,onViewCreated={view=it;created=true})};Text("对话后续正文 / following prose")
                    }}
                }}
            }}
            compose.waitUntil(15000){created};ready(view)
            assertEquals(s.id,Json.parseToJsonElement(js(view,"document.body.dataset.entertainmentKind")).jsonPrimitive.content)
            val browser=Json.parseToJsonElement(Json.parseToJsonElement(js(view,"JSON.stringify(window.__rikkaRenderResult)")).jsonPrimitive.content).jsonObject
            val native=runBlocking {runtime.calculate(compileEntertainmentSpec(s.id,s.example))}
            if(s.id=="astrology") {
                val x=browser["planets"]!!.jsonArray;val y=native["planets"]!!.jsonArray
                x.indices.forEach {i->assertEquals(y[i].jsonObject["longitude"]!!.jsonPrimitive.double,x[i].jsonObject["longitude"]!!.jsonPrimitive.double,1e-8)}
                assertEquals("false",js(view,"/NaN|Infinity/.test(document.querySelector('svg').outerHTML)"))
                assertEquals("none",Json.parseToJsonElement(js(view,"getComputedStyle(document.querySelector('.science-controls')).display")).jsonPrimitive.content)
            }else assertEquals(native,browser)
            val before=view.height
            js(view,"document.querySelectorAll('details')[0].open=true;true")
            if(s.id!="astrology")compose.waitUntil(5000){view.height>before}
            assertTrue(view.height>=before)
            val meta=js(view,"JSON.stringify({kind:document.body.dataset.entertainmentKind,fg:getComputedStyle(document.body).color,bg:getComputedStyle(document.body).backgroundColor,width:innerWidth,scroll:document.documentElement.scrollWidth})")
            results.put(JSONObject(Json.parseToJsonElement(meta).jsonPrimitive.content).put("dark",dark).put("scale",scale))
            capture("inline-${s.id}-$dark-$scale")
            if(s.id=="astrology"){
                instrumentation.runOnMainSync {view.loadDataWithBaseURL("https://rikkahub.local",prepareFullscreenPreviewHtml(html),"text/html","UTF-8",null)}
                val deadline=SystemClock.elapsedRealtime()+15000
                while(js(view,"document.body.hasAttribute('data-scientific-fullscreen')")!="true" && SystemClock.elapsedRealtime()<deadline)Thread.sleep(100)
                ready(view)
                assertEquals("flex",Json.parseToJsonElement(js(view,"getComputedStyle(document.querySelector('.science-controls')).display")).jsonPrimitive.content)
                val beforeZoom=js(view,"document.querySelector('.science-viewport').__scienceTransform.scale").toDouble()
                js(view,"document.querySelector('.science-controls button').click();true")
                assertTrue(js(view,"document.querySelector('.science-viewport').__scienceTransform.scale").toDouble()>beforeZoom)
                js(view,"document.querySelectorAll('.science-controls button')[2].click();true")
                assertEquals(beforeZoom,js(view,"document.querySelector('.science-viewport').__scienceTransform.scale").toDouble(),.000001)
                capture("fullscreen-astrology-$dark-$scale")
            }
        }
        out.resolve("render-results.json").writeText(results.toString(2))
    }

    @Test fun standardChatFenceSupportsSourceToggleAndGlobalOptOut() {
        var enabled by mutableStateOf(true)
        var language by mutableStateOf("astrology")
        var code by mutableStateOf(ASTROLOGY_EXAMPLE)
        compose.runOnUiThread {host.setContent {
            val nav=remember {Navigator(mutableListOf(Screen.AssistantLocalTool(Assistant().id.toString())))}
            val toaster=com.dokar.sonner.rememberToasterState()
            val settings=remember(enabled){Settings().let {it.copy(displaySetting=it.displaySetting.copy(entertainmentRenderingEnabled=enabled))}}
            CompositionLocalProvider(LocalSettings provides settings,LocalNavController provides nav,LocalToaster provides toaster) {
                MaterialTheme {Surface(Modifier.fillMaxSize()) {Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text("模型回复：以下为合成数据");HighlightCodeBlock(code,language);Text("对话继续。")
                }}}
            }
        }}
        fun views():List<WebView> {
            val found=mutableListOf<WebView>()
            instrumentation.runOnMainSync {
                fun walk(v:android.view.View){if(v is WebView)found+=v;if(v is android.view.ViewGroup)(0 until v.childCount).forEach {walk(v.getChildAt(it))}}
                walk(host.window.decorView)
            };return found
        }
        for(s in entertainmentRendererSpecs){
            compose.runOnUiThread {language=s.id;code=s.example}
            compose.waitForIdle()
            compose.waitUntil(15000){views().isNotEmpty()};ready(views().last())
            assertEquals(s.id,Json.parseToJsonElement(js(views().last(),"document.body.dataset.entertainmentKind")).jsonPrimitive.content)
            compose.waitUntil(5000){
                val web=views().last()
                val expected=js(web,"document.getElementById('renderer').scrollHeight*${web.width}/innerWidth").toDoubleOrNull()?:Double.MAX_VALUE
                web.height>=expected-8
            }
            capture("chat-fence-${s.id}")
            compose.onNodeWithContentDescription(context.getString(R.string.code_block_source)).performClick()
            compose.waitUntil(5000){views().isEmpty()}
            compose.onAllNodesWithContentDescription(context.getString(R.string.code_block_preview)).onFirst().performClick()
            compose.waitUntil(15000){views().isNotEmpty()};ready(views().last())
        }
        compose.runOnUiThread {enabled=false}
        compose.waitUntil(5000){views().isEmpty()}
        compose.onNodeWithTag("highlight-code-block").assertIsDisplayed()
        capture("chat-source-optout")
    }
}
