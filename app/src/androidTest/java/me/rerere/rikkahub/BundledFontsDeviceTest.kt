package me.rerere.rikkahub

import android.annotation.SuppressLint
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

class BundledFontsDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var host: ComponentActivity
    private val output get() = File(instrumentation.targetContext.filesDir, "bundled-fonts").apply { mkdirs() }
    private val samples = listOf(
        Triple(LocalFontStyle.CAVEAT, "", "Handwritten Café"),
        Triple(LocalFontStyle.WENKAI_GB, "zh-Hans", "春风又绿江南岸。真眞 為爲 緒緖 臺台 裏裡 ｌ".replace("ｌ", "")),
        Triple(LocalFontStyle.WENKAI_TC, "zh-Hant", "春風又綠江南岸。真眞 為爲 緒緖 臺台 裏裡。"),
        Triple(LocalFontStyle.KLEE_ONE, "ja", "春の風。が が ぱ ぱ ゝゞヽヾ。"),
        Triple(LocalFontStyle.HINA_MINCHO, "ja", "花の色。「文学」が が ゝゞヽ。"),
    )

    @Before fun launch() {
        check(instrumentation.targetContext.packageName in setOf(
            "me.rerere.rikkahub.revised.fontfoundationqa",
            "me.rerere.rikkahub.revised.debug",
        )) { "Use an isolated font QA or standalone Debug package" }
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

    @Test fun realBundledNativeFontsAndRejectedContentPreserveText() {
        val registry = LocalFontRegistry.verifyAssets { instrumentation.targetContext.assets.open(it) }
        assertEquals(LocalFontStyle.entries, registry.available)
        val results = JSONArray()
        for ((font, lang, sample) in samples) {
            var dark by mutableStateOf(false); var large by mutableStateOf(false)
            val text = buildAnnotatedString {
                append("普通正文\n")
                pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, lang)
                pushStringAnnotation(LOCAL_FONT_TAG, font.id); append(sample); pop(); pop()
                append("\n")
                pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, lang)
                pushStringAnnotation(LOCAL_FONT_TAG, font.id); append("错误混排 🫫 →"); pop(); pop()
            }
            compose.runOnUiThread { host.setContent {
                // Isolate explicit local spans from the user's new regional prose defaults.
                CompositionLocalProvider(LocalSettings provides Settings().let { settings ->
                    settings.copy(displaySetting = settings.displaySetting.copy(
                        regionalFontZhHans = "", regionalFontZhHant = "", regionalFontJapanese = ""))
                }) {
                    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                        Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                            Text(font.title)
                            LinkText(text, Modifier.testTag("font-sample"), style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (large) 20.8.sp else 16.sp))
                        } }
                    }
                }
            } }
            for (mode in 0..3) {
                compose.runOnUiThread { dark = mode % 2 == 1; large = mode >= 2 }
                compose.waitForIdle()
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithTag("font-sample").assertTextEquals(text.text).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                val resolved = layout.layoutInput.text.getStringAnnotations(RESOLVED_LOCAL_FONT_TAG, 0, text.length)
                assertEquals(1, resolved.size); assertEquals(font.id, resolved.single().item)
                assertEquals(sample, text.text.substring(resolved.single().start, resolved.single().end))
                if (font.languageScope != "unrestricted") {
                    val face = layout.layoutInput.text.spanStyles.last { it.start == resolved.single().start && it.end == resolved.single().end && it.item.fontFamily != null }.item
                    assertEquals(font.shapingLocale, face.localeList!!.single().toLanguageTag())
                    assertEquals(androidx.compose.ui.text.font.FontSynthesis.None, face.fontSynthesis)
                }
                assertFalse(layout.didOverflowHeight)
                assertEquals(if (font == LocalFontStyle.KLEE_ONE) 2 else 0,
                    layout.layoutInput.text.getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, text.length).size)
                capture("native-${font.id}-$mode")
                results.put(JSONObject().put("font", font.id).put("mode", mode).put("raw_text_preserved", true).put("mixed_rejected", true))
            }
        }
        output.resolve("native.json").writeText(results.toString(2))
    }

    @Test fun actualNativeGlyphSourceRemainsPinnedAcrossProcessLocales() {
        val javaBefore = java.util.Locale.getDefault()
        val androidBefore = android.os.LocaleList.getDefault()
        val results = JSONArray()
        val hashes = mutableMapOf<android.graphics.fonts.Font, String>()
        val signatures = mutableMapOf<String, String>()
        val han = "骨直令返辺辻葛祇漢字。"
        try {
            for (hostLanguage in listOf("en-US", "zh-CN", "zh-TW", "ja-JP", "ko-KR")) {
                // Test-process only: do not modify phone/global locale settings.
                android.os.LocaleList.setDefault(android.os.LocaleList(java.util.Locale.forLanguageTag(hostLanguage)))
                for (font in LocalFontStyle.entries.filter { it.languageScope != "unrestricted" }) {
                    val annotated = buildAnnotatedString {
                        pushStringAnnotation(LOCAL_FONT_LANGUAGE_TAG, font.shapingLocale)
                        pushStringAnnotation(LOCAL_FONT_TAG, font.id); append(han); pop(); pop()
                    }
                    var typeface: android.graphics.Typeface? = null
                    compose.runOnUiThread { host.setContent {
                        val families = me.rerere.rikkahub.ui.theme.rememberLocalFontFamilies(annotated)
                        val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
                        typeface = resolver.resolve(families[font], androidx.compose.ui.text.font.FontWeight.Normal,
                            androidx.compose.ui.text.font.FontStyle.Normal, androidx.compose.ui.text.font.FontSynthesis.None).value as android.graphics.Typeface
                        CompositionLocalProvider(LocalSettings provides Settings()) {
                            MaterialTheme { Surface { LinkText(annotated, Modifier.fillMaxWidth().padding(24.dp).testTag("pinned-han")) } }
                        }
                    } }
                    compose.waitForIdle()
                    compose.onNodeWithTag("pinned-han").assertTextEquals(han).assertIsDisplayed()
                    val paint = android.graphics.Paint().apply {
                        this.typeface = requireNotNull(typeface); textSize = 32f
                        textLocale = java.util.Locale.forLanguageTag(font.shapingLocale)
                        fontFeatureSettings = "'locl' 1"
                    }
                    val shaped = android.graphics.text.TextRunShaper.shapeTextRun(han, 0, han.length, 0, han.length, 0f, 0f, false, paint)
                    assertTrue(shaped.glyphCount() > 0)
                    val signature = (0 until shaped.glyphCount()).joinToString(";") { index ->
                        val actual = shaped.getFont(index)
                        val hash = hashes.getOrPut(actual) {
                            val digest = java.security.MessageDigest.getInstance("SHA-256")
                            digest.update(actual.buffer.duplicate().apply { clear() })
                            digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                        }
                        assertEquals("${font.id} $hostLanguage actual glyph source", font.sha256, hash)
                        assertTrue(shaped.getGlyphId(index) != 0)
                        "${shaped.getGlyphId(index)}:${shaped.getGlyphX(index)}:${shaped.getGlyphY(index)}"
                    }
                    assertEquals(signature, signatures.getOrPut(font.id) { signature })
                    if (hostLanguage == "en-US") capture("native-pinned-${font.id}")
                    results.put(JSONObject().put("font", font.id).put("host_locale", hostLanguage)
                        .put("shaping_locale", font.shapingLocale).put("actual_font_sha256", font.sha256).put("glyphs", shaped.glyphCount()))
                }
            }
        } finally {
            android.os.LocaleList.setDefault(androidBefore)
            java.util.Locale.setDefault(javaBefore)
        }
        output.resolve("native-origins.json").writeText(results.toString(2))
    }

    private fun js(view: WebView, source: String): String {
        val latch = CountDownLatch(1); var result = "null"
        instrumentation.runOnMainSync { view.evaluateJavascript(source) { result = it; latch.countDown() } }
        check(latch.await(5, TimeUnit.SECONDS)); return result
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun productionWebViewUsesBundledFontsAndRejectsWrongLanguagesAndObjects() {
        val results = JSONArray(); val blocked = mutableListOf<String>()
        val source = samples.joinToString("") { (font, lang, text) -> "<p><span data-font='${font.id}' lang='$lang'>$text</span></p>" } +
            "<p><span data-font='klee-one' lang='zh'>错误语言</span><span data-font='caveat'>Mixed 🫫</span></p>" +
            "<vertical lang='ja'><span data-font='klee-one' lang='ja'>「春の風。」が が。</span><ruby>漢字<rt>かんじ</rt></ruby></vertical>"
        for (dark in listOf(false, true)) for (large in listOf(false, true)) {
            val html = buildAcademicProsePage(Jsoup.parseBodyFragment(source).body().childNodes(), LinguisticRenderingSettings(), true,
                if (dark) darkColorScheme() else lightColorScheme(), fontSize = if (large) 20.8f else 16f)
            lateinit var view: WebView
            instrumentation.runOnMainSync {
                view = WebView(host).apply {
                    settings.javaScriptEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false
                    setBackgroundColor(if (dark) 0xff1c1b20.toInt() else 0xfffffbff.toInt())
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                            if (request.isForMainFrame && request.url.scheme == "data") return null
                            val uri = request.url
                            val input = runCatching {
                                check(uri.scheme == "https" && uri.host == "rikkahub.local" && uri.path.orEmpty().startsWith("/assets/"))
                                instrumentation.targetContext.assets.open(uri.path!!.removePrefix("/assets/"))
                            }.getOrElse { synchronized(blocked) { blocked += uri.toString() }; ByteArrayInputStream(ByteArray(0)) }
                            val mime = when (uri.path.orEmpty().substringAfterLast('.')) { "js" -> "text/javascript"; "css" -> "text/css"; "ttf" -> "font/ttf"; else -> "application/octet-stream" }
                            return WebResourceResponse(mime, "UTF-8", input)
                        }
                    }
                }
                host.setContentView(android.widget.FrameLayout(host).apply {
                    fitsSystemWindows = true
                    addView(view, android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
                })
                view.loadDataWithBaseURL("https://rikkahub.local/", html, "text/html", "UTF-8", null)
            }
            try {
                val deadline = SystemClock.elapsedRealtime() + 15000
                while (SystemClock.elapsedRealtime() < deadline &&
                    js(view, "window.__rikkaRenderStatus==='ready' && innerWidth>100") != "true") Thread.sleep(100)
                assertEquals("true", js(view, "window.__rikkaRenderStatus==='ready'"))
                for ((font) in samples) assertEquals("true", js(view, "document.fonts.check('400 16px ${font.cssFamily}')"))
                assertEquals("6", js(view, "document.querySelectorAll('[data-font]').length"))
                assertEquals("true", js(view, "[...document.querySelectorAll('[data-font]')].every(n=>!n.textContent.includes('🫫')&&!n.textContent.includes('错误语言'))"))
                val viewport = js(view, "JSON.stringify({width:innerWidth,scroll:document.documentElement.scrollWidth,root:document.getElementById('academic').getBoundingClientRect().width})")
                output.resolve("viewport.json").writeText(viewport)
                assertEquals(viewport, "true", js(view, "document.documentElement.scrollWidth<=innerWidth+2"))
                capture("web-${if (dark) "dark" else "light"}-${if (large) "130" else "100"}")
                results.put(JSONObject().put("dark", dark).put("large", large).put("bundled_fonts", samples.size))
            } finally { instrumentation.runOnMainSync { view.destroy() } }
        }
        assertTrue(blocked.toString(), blocked.isEmpty())
        output.resolve("web.json").writeText(JSONObject().put("scenes", results).put("blocked_requests", JSONArray(blocked)).toString(2))
    }
}
