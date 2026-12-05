package me.rerere.rikkahub

import android.annotation.SuppressLint
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.render.*
import me.rerere.rikkahub.ui.components.richtext.*
import me.rerere.rikkahub.ui.context.LocalSettings
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.junit.*
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Full fonts are test-APK assets. No candidate is made available in the app. */
class JapaneseFontDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var host: ComponentActivity
    private val output get() = File(instrumentation.targetContext.filesDir, "japanese-fonts").apply { mkdirs() }
    private val fonts = listOf(LocalFontStyle.KLEE_ONE, LocalFontStyle.HINA_MINCHO)
    private val testRegistry get() = LocalFontRegistry.bundled().let {
        it.copy(states = it.states + fonts.associateWith { LocalFontAvailability.READY })
    }

    @Before fun launch() {
        check(instrumentation.targetContext.packageName.endsWith(".fontfoundationqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/me.rerere.rikkahub.FontFoundationQaActivity"
        )).use { it.readBytes() }
        val deadline = SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && SystemClock.elapsedRealtime() < deadline) {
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

    private fun capture(name: String) {
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try { output.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        finally { bitmap.recycle() }
    }

    @Test fun nativeJapaneseMixedTextPreservesKanaAndUsesSystemFallbackForMissingGlyphs() {
        val results = JSONArray()
        for (font in fonts) {
            val started = SystemClock.elapsedRealtimeNanos()
            val family = FontFamily(Font("font-probe/${font.asset.substringAfterLast('/')}", instrumentation.context.assets))
            val face = Typeface.createFromAsset(instrumentation.context.assets, "font-probe/${font.asset.substringAfterLast('/')}")
            val loadMs = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000.0
            var dark by mutableStateOf(false)
            var large by mutableStateOf(false)
            val raw = "春の風、花の色。「日本語」『文学』。\nが か\u3099 ぱ は\u309a ｶﾞﾊﾟ。ゝゞヽヾ 々\n‖―　′″ 〱〲〳〴〵 𠮷𩸽\n辻\uDB40\uDD00 葛\uDB40\uDD00 𝓐 →"
            val original = buildAnnotatedString {
                append("普通正文\n")
                pushStringAnnotation(LOCAL_FONT_TAG, font.id); append(raw); pop()
                append("\n普通正文")
            }
            val styled = original.withLocalFontStyles(mapOf(font to family), testRegistry)
            assertEquals(original.text, styled.text)
            compose.runOnUiThread { host.setContent {
                CompositionLocalProvider(LocalSettings provides Settings()) {
                    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                        Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                            Text(font.title)
                            LinkText(styled, Modifier.testTag("japanese"),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (large) 20.8.sp else 16.sp))
                        } }
                    }
                }
            } }
            for (mode in 0..3) {
                compose.runOnUiThread { dark = mode % 2 == 1; large = mode >= 2 }
                compose.waitForIdle()
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithTag("japanese").assertTextEquals(original.text).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                assertFalse(layout.didOverflowHeight)
                assertEquals(if (font == LocalFontStyle.KLEE_ONE) 2 else 0,
                    layout.layoutInput.text.getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, original.length).size)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = face
                    textSize = with(layout.layoutInput.density) { (if (large) 20.8.sp else 16.sp).toPx() }
                }
                val bounds = android.graphics.Rect()
                paint.getTextBounds("〱〲〳〴〵", 0, 5, bounds)
                val line = layout.getLineForOffset(original.text.indexOf("〱"))
                assertTrue("Repetition glyph ink exceeds its line box", layout.getLineBottom(line) - layout.getLineTop(line) >= bounds.height() - 1f)
                capture("native-${font.id}-$mode")
            }
            val system = Paint().apply { typeface = Typeface.DEFAULT; textSize = 32f }
            val sourcePaint = Paint().apply { typeface = face; textSize = 32f }
            val ink = android.graphics.Rect()
            sourcePaint.getTextBounds("〱〲〳〴〵", 0, 5, ink)
            val missing = JSONObject()
            for (probe in listOf("‖", "ヾ", "〱", "〲", "〳", "〴", "〵", "𠮷", "𩸽")) missing.put(probe, system.hasGlyph(probe))
            results.put(JSONObject().put("id", font.id).put("test_asset_initial_ms", loadMs)
                .put("system_has_glyph_probes_not_source_cmap", missing).put("repetition_ink_height_at_32px", ink.height()).put("raw_source_preserved", true))
        }
        assertEquals(listOf("caveat"), LocalFontStyles.registry.available.map { it.id })
        output.resolve("native.json").writeText(results.toString(2))
    }

    private fun js(view: WebView, source: String): String {
        val latch = CountDownLatch(1); var result = "null"
        instrumentation.runOnMainSync { view.evaluateJavascript(source) { result = it; latch.countDown() } }
        check(latch.await(5, TimeUnit.SECONDS)); return result
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun offlineWebViewJapaneseVerticalRubyAndSourceRemainReadable() {
        val results = JSONArray(); val blocked = mutableListOf<String>(); val console = mutableListOf<String>()
        for (font in fonts) for (dark in listOf(false, true)) for (large in listOf(false, true)) {
            val source = "<p><span data-font='${font.id}'>春の風。が か\u3099 ぱ は\u309a 𠮷𩸽 辻\uDB40\uDD00 葛\uDB40\uDD00。<ruby>漢字<rt>かんじ</rt></ruby></span></p>" +
                "<vertical><span data-font='${font.id}'>「春の風。」『花の色』、。！？ー〜。<ruby>古文<rt>こぶん</rt></ruby><tcy>12</tcy>年。ゝゞヽヾ 々 〱〲〳〴〵。</span></vertical>"
            val colors = if (dark) darkColorScheme() else lightColorScheme()
            val previous = LocalFontStyles.registry
            val html = try {
                LocalFontStyles.publishVerified(testRegistry)
                buildAcademicProsePage(Jsoup.parseBodyFragment(source).body().childNodes(), LinguisticRenderingSettings(), true,
                    colors, fontSize = if (large) 20.8f else 16f)
                    .replace("</head>", "<link rel='stylesheet' href='https://rikkahub.local/assets/html/renderers/japanese-font-probe.css'></head>")
            } finally { LocalFontStyles.publishVerified(previous) }
            lateinit var view: WebView
            instrumentation.runOnMainSync {
                view = WebView(host).apply {
                    settings.javaScriptEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                            synchronized(console) { console += "${message.messageLevel()}: ${message.message()}" }; return true
                        }
                    }
                    setBackgroundColor(if (dark) 0xff1c1b20.toInt() else 0xfffffbff.toInt())
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val uri = request.url; val path = uri.path.orEmpty()
                            // WebView may surface loadDataWithBaseURL's own
                            // synthetic document here. Only subresources use
                            // the offline asset router.
                            if (request.isForMainFrame && uri.scheme == "data") return null
                            val filename = path.substringAfterLast('/')
                            val input = runCatching {
                                check(uri.scheme == "https" && uri.host == "rikkahub.local" && path.startsWith("/assets/"))
                                when {
                                    filename == "japanese-font-probe.css" -> instrumentation.context.assets.open("font-probe/font-probe.css")
                                    fonts.any { it.asset.substringAfterLast('/') == filename } -> instrumentation.context.assets.open("font-probe/$filename")
                                    else -> instrumentation.targetContext.assets.open(path.removePrefix("/assets/"))
                                }
                            }.getOrElse { synchronized(blocked) { blocked += uri.toString() }; ByteArrayInputStream(ByteArray(0)) }
                            val mime = when (filename.substringAfterLast('.')) { "js" -> "text/javascript"; "css" -> "text/css"; "ttf" -> "font/ttf"; else -> "application/octet-stream" }
                            return WebResourceResponse(mime, "UTF-8", input)
                        }
                    }
                }
                host.setContentView(view)
                view.loadDataWithBaseURL("https://rikkahub.local/", html, "text/html", "UTF-8", null)
            }
            try {
                val deadline = SystemClock.elapsedRealtime() + 15000
                while (SystemClock.elapsedRealtime() < deadline && js(view, "window.__rikkaRenderStatus==='ready'") != "true") Thread.sleep(100)
                val diagnostic = js(view, "JSON.stringify({status:window.__rikkaRenderStatus,ready:document.readyState,body:document.body?.innerText,fonts:document.fonts.status})")
                output.resolve("web-diagnostic.json").writeText(JSONObject().put("page", diagnostic).put("blocked", JSONArray(blocked)).put("console", JSONArray(console)).toString(2))
                assertEquals(diagnostic + "; " + console + "; " + blocked, "true", js(view, "window.__rikkaRenderStatus==='ready'"))
                assertEquals("true", js(view, "document.fonts.check('400 16px ${font.cssFamily}')"))
                assertEquals("true", js(view, "getComputedStyle(document.querySelector('[data-font]')).fontFamily.includes('${font.cssFamily}')"))
                assertEquals("true", js(view, "document.getElementById('academic').textContent.includes(String.fromCodePoint(0x304b,0x3099)) && document.getElementById('academic').textContent.includes(String.fromCodePoint(0x8fbb,0xe0100))"))
                assertEquals("\"vertical-rl\"", js(view, "getComputedStyle(document.querySelector('.vertical-rl')).writingMode"))
                assertEquals("true", js(view, "document.documentElement.scrollWidth<=innerWidth+2"))
                assertEquals("0", js(view, "document.querySelectorAll('.math-error').length"))
                capture("web-${font.id}-${if (dark) "dark" else "light"}-${if (large) "130" else "100"}")
                results.put(JSONObject().put("id", font.id).put("dark", dark).put("font_percent", if (large) 130 else 100).put("ready", true))
            } finally { instrumentation.runOnMainSync { view.destroy() } }
        }
        assertTrue(blocked.toString(), blocked.isEmpty())
        output.resolve("web.json").writeText(JSONObject().put("scenes", results).put("blocked_requests", JSONArray(blocked)).toString(2))
    }
}
