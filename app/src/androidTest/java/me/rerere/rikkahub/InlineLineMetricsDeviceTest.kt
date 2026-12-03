package me.rerere.rikkahub

import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.richtext.MarkdownRenderMode
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Synthetic production paragraphs only; never touches a user's chat or settings. */
class InlineLineMetricsDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var host: ComponentActivity
    private var source by mutableStateOf("")
    private var dark by mutableStateOf(false)
    private var scale by mutableStateOf(1f)
    private var mode by mutableStateOf(MarkdownRenderMode.STANDARD)

    @Before fun launch() {
        check(instrumentation.targetContext.packageName.endsWith(".inlinemetricsqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/androidx.activity.ComponentActivity"
        )).use { it.readBytes() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && android.os.SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>().firstOrNull()?.let { host = it }
            }
            Thread.sleep(100)
        }
        check(::host.isInitialized)
        compose.runOnUiThread { host.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides dark,
                LocalDensity provides Density(density.density, scale)) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp).verticalScroll(rememberScrollState())) {
                        MarkdownBlock(source, renderMode = mode, style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp))
                    } }
                }
            }
        } }
    }
    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val dir = File(instrumentation.targetContext.filesDir, "inline-metrics").apply { mkdirs() }
        try { File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        finally { bitmap.recycle() }
    }

    private fun assertInlineBounds(marker: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(marker, substring = true).onFirst()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val text = layout.layoutInput.text
        val placeholders = text.getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, text.length)
        assertTrue("Expected native inline content for $marker", placeholders.isNotEmpty())
        assertEquals(placeholders.size, layout.placeholderRects.size)
        placeholders.forEachIndexed { index, range ->
            val rect = requireNotNull(layout.placeholderRects[index])
            val line = layout.getLineForOffset(range.start)
            assertTrue("Inline top was clipped: $marker, $rect", rect.top >= -.5f)
            assertTrue("Inline bottom was clipped: $marker", rect.bottom <= layout.size.height + .5f)
            if (line > 0) assertTrue("Overlaps previous line: $marker", rect.top >= layout.getLineBottom(line - 1) - .5f)
            if (line < layout.lineCount - 1) assertTrue("Overlaps next line: $marker", rect.bottom <= layout.getLineTop(line + 1) + .5f)
        }
    }

    @Test fun nativeInlineLimitsAndRubyStayInsideTheirOwnLines() {
        val samples = listOf(
            "${'$'}\\displaystyle\\int\\limits_{-\\infty}^{+\\infty}e^{-x^2}\\,dx${'$'}",
            "${'$'}\\displaystyle\\sum_{i=0}^{n}\\frac{1}{i+1}${'$'}",
            "${'$'}\\displaystyle\\prod_{k=1}^{n}k${'$'}",
            "<ruby>汉字<rt>hàn zì</rt></ruby>",
            "<ruby>物語<rt>ものがたり</rt></ruby> ${'$'}\\sum_{k=0}^{n}k${'$'}",
        )
        var cases = 0
        for (isDark in listOf(false, true)) for (role in MarkdownRenderMode.entries) for ((i, sample) in samples.withIndex()) {
            val marker = "CASE_${i}_${isDark}_${role.name}"
            compose.runOnIdle {
                dark = isDark; mode = role; scale = if (isDark) 1.6f else 1f
                source = "$marker 上一行  \n中间 $sample 后文  \nFOLLOWING 下一行"
            }
            compose.waitUntil(15000) { compose.onAllNodesWithText(marker, substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertInlineBounds(marker)
            if (i == 4) capture("native-${role.name}-$isDark")
            cases++
        }
        File(instrumentation.targetContext.filesDir, "inline-metrics/native.json").writeText("{\"cases\":$cases,\"passed\":true}")
    }

    @Test fun scrollingMixedInlineParagraphsKeepsLineMetrics() {
        var cases = 0
        for (isDark in listOf(false, true)) for (role in MarkdownRenderMode.entries) {
            val prefix = "SCROLL_${isDark}_${role.name}_"
            compose.runOnIdle {
                dark = isDark; mode = role; scale = if (isDark) 1.6f else 1f
                source = (0..11).joinToString("\n\n") { index ->
                    "$prefix$index 上一行  \n中间 <ruby>物語<rt>ものがたり</rt></ruby> ${'$'}\\sum_{k=0}^{n}k${'$'} 后文  \n下一行"
                }
            }
            compose.waitUntil(15000) { compose.onAllNodesWithText(prefix + "11", substring = true).fetchSemanticsNodes().isNotEmpty() }
            for (index in listOf(11, 0, 11)) {
                compose.onAllNodesWithText(prefix + index, substring = true).onFirst().performScrollTo().assertIsDisplayed()
                assertInlineBounds(prefix + index)
                if (index == 0) compose.onRoot().performTouchInput { swipeUp() }
                else compose.onRoot().performTouchInput { swipeDown() }
            }
            assertTrue("Simple annotated prose must remain native while scrolling", webViews().isEmpty())
            cases++
        }
        File(instrumentation.targetContext.filesDir, "inline-metrics/scroll.json").writeText("{\"cases\":$cases,\"positions\":12,\"swipes\":12,\"passed\":true}")
    }

    private fun webViews(): List<WebView> {
        val found = mutableListOf<WebView>()
        instrumentation.runOnMainSync {
            fun visit(view: android.view.View) {
                if (view is WebView && view.isShown) found.add(view)
                if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            visit(host.window.decorView)
        }
        return found
    }
    private fun js(view: WebView, script: String): String {
        val latch = CountDownLatch(1); var value = "null"
        instrumentation.runOnMainSync { view.evaluateJavascript(script) { value = it; latch.countDown() } }
        check(latch.await(5, TimeUnit.SECONDS)); return value
    }

    @Test fun chemistryAndBrowserRubyReserveAnnotationHeight() {
        var cases = 0
        for (isDark in listOf(false, true)) for (role in MarkdownRenderMode.entries) {
            val marker = "CASE_${isDark}_${role.name}"
            compose.runOnIdle {
                dark = isDark; mode = role; scale = if (isDark) 1.6f else 1f
                source = "$marker 上一行正文 ABC  \n中间 <ruby>汉字<rt>hàn zì</rt></ruby> \\ce{N2 + 3H2 <=>[\\Delta][Fe] 2NH3} 后文  \n下一行正文 XYZ"
            }
            var view: WebView? = null
            compose.waitUntil(15000) {
                webViews().firstOrNull { js(it, "window.__rikkaRenderStatus==='ready' && !!document.querySelector('.katex') && document.getElementById('academic').textContent.includes('$marker')") == "true" }?.also { view = it } != null
            }
            val web = requireNotNull(view)
            val density = instrumentation.targetContext.resources.displayMetrics.density
            compose.waitUntil(5000) {
                compose.waitForIdle()
                web.height / density >= js(web, "Math.ceil(document.getElementById('academic').getBoundingClientRect().height)").toFloat() - 2
            }
            assertEquals("0", js(web, "document.querySelectorAll('.math-error').length"))
            assertEquals("true", js(web, "(()=>{const rt=document.querySelector('rt').getBoundingClientRect(),box=document.querySelector('.prose-ruby').getBoundingClientRect();return rt.top>=box.top && rt.bottom<=box.bottom})()"))
            assertEquals("true", js(web, "(()=>{const box=document.querySelector('.prose-math').getBoundingClientRect(),math=document.querySelector('.katex-html');const w=document.createTreeWalker(math,NodeFilter.SHOW_TEXT);let n;while(n=w.nextNode())if(n.textContent.trim()){const r=document.createRange();r.selectNodeContents(n);for(const q of r.getClientRects())if(q.top<box.top-.5||q.bottom>box.bottom+.5)return false;}return true;})()"))
            val painted = CountDownLatch(1)
            instrumentation.runOnMainSync { web.postVisualStateCallback(android.os.SystemClock.uptimeMillis(), object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) { painted.countDown() }
            }) }
            check(painted.await(5, TimeUnit.SECONDS))
            capture("chemistry-${role.name}-$isDark");cases++
        }
        File(instrumentation.targetContext.filesDir, "inline-metrics/browser.json").writeText("{\"cases\":$cases,\"passed\":true}")
    }
}
