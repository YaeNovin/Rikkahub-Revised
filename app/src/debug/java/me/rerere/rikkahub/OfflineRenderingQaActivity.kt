package me.rerere.rikkahub

import android.os.Bundle
import android.webkit.WebView as AndroidWebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.components.webview.*
import me.rerere.rikkahub.ui.context.*
import me.rerere.rikkahub.ui.pages.chat.ChatList
import me.rerere.rikkahub.ui.pages.webview.prepareFullscreenPreviewHtml
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import java.io.File

/** Debug-only fixed synthetic content. No providers, real conversation data or persisted preferences. */
class OfflineRenderingQaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidWebView.setWebContentsDebuggingEnabled(true)
        val id=intent.getStringExtra("fixture")?:"tracery"
        val dark=intent.getBooleanExtra("dark",true)
        val scale=intent.getFloatExtra("scale",1f).coerceIn(.5f,3f)
        val mode=intent.getStringExtra("mode")?:"full"
        val role=intent.getStringExtra("role")?:"assistant"
        val gated=intent.getBooleanExtra("gated",false)
        val sky=parseScientificData(SKY_MAP_EXAMPLE)
        val (language,source)=when(id) {
            "celestial" -> "sky_map" to SKY_MAP_EXAMPLE
            "polar" -> "sky_map" to JsonObject(sky+mapOf("projection" to JsonPrimitive("orthographic"),"center" to buildJsonObject {put("longitude",0);put("latitude",90)})).toString()
            "maplibre" -> "sky_map" to JsonObject(sky+mapOf("engine" to JsonPrimitive("maplibre"),"projection" to JsonPrimitive("mercator"))).toString()
            "chart" -> "scientific_chart" to SCIENTIFIC_CHART_EXAMPLE
            "tracery-poem" -> "tracery" to """{"origin":["#时刻#，#花#。\n#风#。"],"时刻":["日暮","清晨"],"花":["桃花寄来一封信","海棠落在窗前"],"风":["远山仍在梦里","纸船驶向月色"]}"""
            "tracery-recursive" -> "tracery" to """{"origin":"#origin#"}"""
            "tracery-literal" -> "tracery" to """{"origin":"<img src=https://external.invalid/x> <script>window.injected=true</script> 😀 /ɪ/ DOUBLEBACKSLASH"}"""
            "abc-long" -> "abc" to ("X:1\nT:Pagination QA\nM:4/4\nL:1/4\nK:C\n" + (1..24).joinToString("\n") { "C D E F | G A B c | c B A G | F E D C |" })
            else -> requireNotNull(RendererCatalog.find(id)) { "Unknown synthetic renderer" }.let { it.id to it.example }
        }
        val colors=if(dark)darkColorScheme()else lightColorScheme()
        val html=when {
            language=="tracery" -> buildTraceryRendererHtml(source,colors,scale)
            language in scientificRendererIds -> buildScientificRendererHtml(language,source,colors,fontScale=scale)
            language in linguisticRendererIds -> buildLinguisticRendererHtml(language,source,colors,"Rendering failed")
            language in setOf("math_plot","sigil","pattern") -> buildGeometryPreviewHtml(language,source,dark)
            language=="terminal" -> buildTerminalPreviewHtml(source,dark)
            language=="mermaid" -> buildMermaidHtml(source,colors)
            language in setOf("svg","html") -> buildCodePreviewHtml(source,language)
            else -> buildInteractiveRendererHtml(requireNotNull(InteractiveCodeRenderer.fromLanguage(language)),source,colors)
        }
        val previewId=if(mode=="controls")WebViewContentCache.store(cacheDir,html)else null
        File(filesDir,"offline-render-qa").apply{mkdirs()}.resolve("fixture.json").writeText(buildJsonObject {
            put("fixture",id);put("dark",dark);put("fontScale",scale);put("mode",mode);put("role",role);put("language",language)
        }.toString())
        setContent {
            MaterialTheme(colorScheme=colors) { Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding()) {
                    Text("Offline QA · $id · ${if(dark)"dark" else "light"} · $mode/$role",Modifier.padding(6.dp),style=MaterialTheme.typography.labelSmall)
                    if(mode=="full") {
                        val content=remember(html){prepareFullscreenPreviewHtml(html,true)}
                        var loaded by remember{mutableStateOf(!gated)}
                        if(!loaded)TextButton(onClick={loaded=true}){Text("加载本地样例")}
                        val state=rememberWebViewState(data=if(loaded)content else "<!doctype html><title>Offline QA ready</title><p>Waiting for local fixture</p>",baseUrl=WEB_VIEW_BASE_URL,settings={
                            blockNetworkLoads=true;allowFileAccess=false;allowContentAccess=false;domStorageEnabled=false
                            useWideViewPort=true;loadWithOverviewMode=false
                        })
                        WebView(state,nativeZoomEnabled=language=="tracery",modifier=Modifier.weight(1f).fillMaxWidth())
                    } else {
                        val assistant=remember{Assistant(name="Offline renderer fixture",enableRollingContextCompression=false)}
                        val settings=remember{Settings(assistants=listOf(assistant),assistantId=assistant.id,
                            displaySetting=DisplaySetting(codeBlockAutoCollapse=false))}
                        val content="# 本地合成文字\n\n本轮只验证离线渲染。\n\n```$language\n$source\n```\n\n结束 · 无模型请求"
                        val conversation=remember{Conversation(assistantId=assistant.id,messageNodes=listOf(
                            (if(role=="user")UIMessage.user(content)else UIMessage.assistant(content)).toMessageNode()))}
                        val toaster=com.dokar.sonner.rememberToasterState()
                        val navigator=remember{Navigator(mutableStateListOf<androidx.navigation3.runtime.NavKey>(Screen.Log).apply { if(previewId!=null)add(Screen.WebView(contentId=previewId)) })}
                        val tts=me.rerere.rikkahub.ui.hooks.rememberCustomTtsState()
                        CompositionLocalProvider(LocalSettings provides settings,LocalNavController provides navigator,
                            LocalToaster provides toaster,LocalTTSState provides tts,LocalDarkMode provides dark) {
                            val list=rememberLazyListState();val haze=dev.chrisbanes.haze.rememberHazeState()
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                val preview=navigator.currentScreen as? Screen.WebView
                                if(preview!=null) {
                                    androidx.activity.compose.BackHandler { navigator.popBackStack() }
                                    me.rerere.rikkahub.ui.pages.webview.WebViewPage(preview.url,preview.contentId,onClose={navigator.popBackStack()})
                                } else ChatList(PaddingValues(8.dp),conversation,list,false,
                                    previewMode=false,settings=settings,hazeState=haze)
                            }
                        }
                    }
                }
            } }
        }
    }
}
