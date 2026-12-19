package me.rerere.rikkahub

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.pages.chat.AssistantBackground
import me.rerere.rikkahub.ui.theme.*
import java.io.File

/** Production materials/renderers with synthetic data; no real conversations,
 * provider requests, global preferences or release-package data are touched. */
class BackdropAppearanceRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        QuoteProbeDiagnostics.brushes.clear()
        QuoteProbeDiagnostics.events.clear()
        val scenario = intent.getStringExtra("scenario") ?: "dialog"
        if (intent.getBooleanExtra("compatQuotes", false)) QuoteShaderRuntime.failed = true
        val material = BackgroundSurfaceStyle.entries.firstOrNull { it.name == intent.getStringExtra("material") }
            ?: BackgroundSurfaceStyle.MICA
        val mode = TextColorMode.entries.firstOrNull { it.name == intent.getStringExtra("mode") }
            ?: TextColorMode.APP_BACKGROUND
        val real = intent.getBooleanExtra("real", false)
        val fixture = File(filesDir, if (real) "quote-reference.jpeg" else "quote-bands.png")
        if (!real) {
            val bitmap = Bitmap.createBitmap(240, 480, Bitmap.Config.ARGB_8888)
            for (y in 0 until 480) for (x in 0 until 240) bitmap.setPixel(x, y,
                if (y < 240) (if (x < 120) 0xFFDC4781.toInt() else 0xFF307FAA.toInt())
                else (if (x < 120) 0xFF253B75.toInt() else 0xFFF6C187.toInt()))
            fixture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        }
        setContent {
            val settings = remember { Settings(dynamicColor = false).let { s -> s.copy(
                displaySetting = s.displaySetting.copy(highlightQuotedText = !intent.getBooleanExtra("highlightsOff", false),
                    quoteHighlightStyle = if(intent.getBooleanExtra("solidQuotes",false)) QuoteHighlightStyle.SOLID else QuoteHighlightStyle.GRADIENT),
                advancedAppearanceSetting = s.advancedAppearanceSetting.copy(
                    textColorMode = mode, overlaySurfaceStyle = material, overlaySurfaceOpacity = .28f,
                    overlaySurfaceBlurRadius = 16f, enableOverlayPerformanceEffects = !intent.getBooleanExtra("effectsOff", false),
                    enableGlobalBackground = true, applyGlobalBackgroundToChat = true,
                    globalBackground = fixture.toURI().toString(), globalBackgroundOpacity = 1f,
                    pageSurfaceStyle = BackgroundSurfaceStyle.TRANSLUCENT,
                )) } }
            RikkahubThemeContent(settings, if (intent.getBooleanExtra("light", false)) ColorMode.LIGHT else ColorMode.DARK, false, false) {
                CompositionLocalProvider(LocalSettings provides settings,
                    LocalQuotePipelineObserver provides { stage ->
                        QuoteProbeDiagnostics.events.add(android.os.SystemClock.uptimeMillis() to stage)
                    }) {
                    if (scenario in setOf("quotes", "quotes-static", "web-quotes")) QuoteProbe(settings, scenario == "web-quotes", scenario != "quotes-static")
                    else OverlayProbe(settings, scenario, material)
                }
            }
        }
    }
}

@Composable
private fun SampleArea() {
    Box(Modifier.size(160.dp, 100.dp).semantics { contentDescription = "overlay-check" })
}

@Composable
private fun OverlayProbe(settings: Settings, scenario: String, material: BackgroundSurfaceStyle) {
    val backdrop = rememberGlassBackdrop()
    var shown by remember { mutableStateOf(false) }
    var nested by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(600); shown = true; delay(900); nested = true }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    LaunchedEffect(shown) { if (scenario == "drawer" && shown) drawer.open() }
    val body = @Composable {
        Column(Modifier.fillMaxSize().glassBackdropSource(backdrop)
            .background(Color(0xFFEC2424)).safeDrawingPadding().padding(18.dp)) {
            Text("ACTUAL CONTENT / $scenario", fontSize = 22.sp, color = Color.White)
            Spacer(Modifier.height(160.dp))
            if (scenario == "menu") Box {
                Text("Anchor", color = Color.White)
                AppearanceDropdownMenu(shown, { shown = false }) { Text("MENU"); SampleArea() }
            }
        }
    }
    CompositionLocalProvider(LocalAppearanceBackground provides AppearanceBackgroundSpec("unused-blue-wallpaper", 1f, 0f)) {
        if (scenario == "drawer") ModalNavigationDrawer(drawerState = drawer, drawerContent = {
            ModalDrawerSheet(drawerContainerColor = Color.Transparent) {
                IsolatedAppearanceSurface(material, .28f, 16f, Modifier.width(280.dp).fillMaxHeight(),
                    backgroundRendering = IsolatedBackgroundRendering.INDEPENDENT,
                    overlayScene = backdrop) { Column(Modifier.padding(top = 180.dp)) { Text("DRAWER"); SampleArea() } }
            }
        }, content = body) else body()
        if (shown) when (scenario) {
            "dialog", "nested" -> AppearanceAlertDialog(onDismissRequest = { shown = false }, confirmButton = {},
                title = { Text("OVERLAY") }, text = {
                    if (scenario == "nested") Column(Modifier.background(Color(0xFF24DC52)).padding(12.dp)) {
                        Box { Text("Nested anchor"); AppearanceDropdownMenu(nested, { nested = false }) {
                            Text("NESTED"); SampleArea()
                        } }
                        Spacer(Modifier.height(220.dp))
                    } else SampleArea()
                })
            "sheet" -> AppearanceModalBottomSheet({ shown = false }) { Text("SHEET"); SampleArea() }
            "fullscreen" -> Dialog({ shown = false }, DialogProperties(usePlatformDefaultWidth = false)) {
                OverlaySceneScope {
                    Column(Modifier.fillMaxSize().background(Color(0xFFEC2424)).padding(top = 120.dp)) {
                        Box { Text("FULLSCREEN"); AppearanceDropdownMenu(nested, { nested = false }) { Text("PREVIEW MENU"); SampleArea() } }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteProbe(settings: Settings, web: Boolean, dynamic: Boolean) {
    val background = settings.resolveChatBackground()
    val geometry = rememberGlassBackdrop()
    val readability = rememberBackgroundReadability(background.background, background.opacity, false)
    val spec = AppearanceBackgroundSpec(background.background, background.opacity, 0f, readability = readability)
    val palette = rememberSpatialQuotePalette(spec, geometry).takeIf { dynamic }
    CompositionLocalProvider(LocalGlassBackdrop provides geometry, LocalAppearanceBackground provides spec,
        LocalQuoteMaskObserver provides { brush, attached ->
            if (attached) QuoteProbeDiagnostics.brushes.add(brush) else QuoteProbeDiagnostics.brushes.remove(brush)
        },
        LocalSpatialQuotePalette provides palette, me.rerere.rikkahub.ui.context.LocalGlobalBackgroundActive provides true) {
        Box(Modifier.fillMaxSize()) {
            AssistantBackground(settings, Modifier.fillMaxSize())
            LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text("QUOTE FIELD / ${if (palette == null) "STATIC" else "READY"} / CANVAS MASK", color = Color.White) }
                items(48, key = { it }) { index ->
                    val sample = if (web) "<vertical>古文</vertical>\n\n“区域色彩 Quote $index，正文与注释。” <ruby data-position=\"under\">字<rt>じ</rt></ruby>"
                    else "正文 $index：“ABCDEFGHIJKLMN，区域色彩测试，中文与外文。” 普通正文。\n\n`\"code stays literal\"`"
                    Box(Modifier.fillMaxWidth().semantics { contentDescription = "quote-row-$index" }) {
                        MarkdownBlock(sample, style = MaterialTheme.typography.bodyLarge.copy(color = Color.White, fontSize = 22.sp))
                    }
                }
            }
        }
    }
}

internal object QuoteProbeDiagnostics {
    val brushes: MutableSet<QuoteMaskBrush> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
    val events = java.util.concurrent.CopyOnWriteArrayList<Pair<Long, String>>()
}
