package me.rerere.rikkahub

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Debug
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.render.LocalFontRegistry
import me.rerere.rikkahub.data.render.LocalFontStyles
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.utils.takeTextClusters
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runners.MethodSorters
import java.io.File

/** Synthetic content in an isolated package. Optional Chinese sources live in
 * the test APK, never in production assets or the model's available-font list. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FontFoundationDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var host: ComponentActivity
    private val output get() = File(instrumentation.targetContext.filesDir, "font-foundation").apply { mkdirs() }

    @Before fun launch() {
        check(instrumentation.targetContext.packageName.endsWith(".fontfoundationqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/me.rerere.rikkahub.FontFoundationQaActivity"
        )).use { it.readBytes() }
        val until = SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && SystemClock.elapsedRealtime() < until) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>().firstOrNull()?.let { host = it }
            }
            Thread.sleep(100)
        }
        check(::host.isInitialized)
    }
    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    private fun memory(label: String) = JSONObject().apply {
        val info = Debug.MemoryInfo(); Debug.getMemoryInfo(info)
        put("label", label); put("pss_kib", info.totalPss)
        put("native_heap_bytes", Debug.getNativeHeapAllocatedSize())
        put("java_used_bytes", Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory())
    }

    @Test fun a00_localFontFirstUseAndRepeatedScrollBudget() {
        val samples = JSONArray(); samples.put(memory("before_local_prose"))
        var dark by mutableStateOf(false)
        val source = buildAnnotatedString {
            append("普通正文 𠮷 e\u0301 辻\uDB40\uDD00：")
            pushStringAnnotation(LOCAL_FONT_TAG, "caveat"); append("Beautiful Café, wrapping handwritten words and flourishes. 𝓐 → 👩🏽‍💻"); pop()
        }
        val started = SystemClock.elapsedRealtime()
        compose.runOnUiThread { host.setContent {
            CompositionLocalProvider(LocalSettings provides Settings()) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    Surface { LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().testTag("font-scroll"), contentPadding = PaddingValues(16.dp)) {
                        items((0 until 120).toList(), key = { it }) { index ->
                            LinkText(source, Modifier.padding(vertical = 8.dp).testTag("font-row-$index"),
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 12.sp))
                        }
                    } }
                }
            }
        } }
        compose.onNodeWithTag("font-row-0").assertIsDisplayed()
        compose.waitForIdle()
        val firstReadyMs = SystemClock.elapsedRealtime() - started
        samples.put(memory("first_visible"))
        repeat(4) { round ->
            compose.onNodeWithTag("font-scroll").performScrollToIndex(119)
            compose.onNodeWithTag("font-row-119").assertIsDisplayed()
            compose.onNodeWithTag("font-scroll").performScrollToIndex(0)
            compose.runOnUiThread { dark = !dark }
            compose.waitForIdle()
            samples.put(memory("cycle_$round"))
        }
        instrumentation.uiAutomation.takeScreenshot()?.let { image ->
            output.resolve("native-local-fonts.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; image.recycle()
        }
        output.resolve("memory.json").writeText(JSONObject().put("first_ready_ms", firstReadyMs)
            .put("rows", 120).put("cycles", 4).put("instrumented_debug_process", true).put("samples", samples).toString(2))
    }

    @Test fun a10_clusterBoundariesAndAssetFailuresOnAndroid() {
        for (cluster in listOf("𛀆", "𠮷", "e\u0301", "辻\uDB40\uDD00", "👩🏽‍💻", "ᚷ\u200dᚨ", "क्ष"))
            for (cut in 1 until 1+cluster.length) assertEquals(cluster, "A", "A${cluster}Z".takeTextClusters(cut))
        val good = LocalFontRegistry.verifyAssets { instrumentation.targetContext.assets.open(it) }
        assertEquals(listOf("caveat"), good.available.map { it.id })
        val missing = LocalFontRegistry.verifyAssets { throw java.io.FileNotFoundException(it) }
        assertTrue(missing.available.isEmpty())
        assertEquals(listOf("caveat"), LocalFontStyles.registry.available.map { it.id })
    }

    @Test fun a20_selectedChineseRegularFacesRenderWithoutChangingModelAvailability() {
        val results = JSONArray()
        for (file in listOf("LXGWWenKaiGB-Regular.ttf", "LXGWWenKaiTC-Regular.ttf")) {
            val path = "font-probe/$file"
            val start = SystemClock.elapsedRealtimeNanos()
            val face = Typeface.createFromAsset(instrumentation.context.assets, path)
            val loadMs = (SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 32f }
            assertTrue(file, paint.hasGlyph("ｌ"))
            val family = FontFamily(Font(path, instrumentation.context.assets))
            var dark by mutableStateOf(false)
            var large by mutableStateOf(false)
            val sample = "春风又绿江南岸。春風又綠江南岸。\n真眞 為爲 緒緖 臺台 裏裡 ｌＬ 𠮷\n辻\uDB40\uDD00 葛\uDB40\uDD00 e\u0301 → ∑ 𝓐"
            compose.runOnUiThread { host.setContent {
                CompositionLocalProvider(LocalSettings provides Settings()) {
                    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                        Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                            Text(file)
                            LinkText(AnnotatedString(sample), Modifier.testTag("chinese-sample"),
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = family, fontSize = if (large) 20.8.sp else 16.sp))
                        } }
                    }
                }
            } }
            for (mode in 0..3) {
                compose.runOnUiThread { dark = mode % 2 == 1; large = mode >= 2 }
                compose.waitForIdle();compose.onNodeWithTag("chinese-sample").assertTextEquals(sample).assertIsDisplayed()
                instrumentation.uiAutomation.takeScreenshot()?.let { image ->
                    output.resolve("${file.removeSuffix(".ttf")}-${mode}.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; image.recycle()
                }
            }
            results.put(JSONObject().put("file", file).put("test_asset_first_load_ms", loadMs)
                .put("fullwidth_l", true).put("model_fonts", JSONArray(LocalFontStyles.registry.available.map { it.id })))
        }
        output.resolve("chinese.json").writeText(results.toString(2))
    }
}
