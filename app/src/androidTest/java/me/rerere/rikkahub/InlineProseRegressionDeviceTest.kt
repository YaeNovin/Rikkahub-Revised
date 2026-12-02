package me.rerere.rikkahub

import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.richtext.MarkdownRenderMode
import me.rerere.rikkahub.ui.context.LocalSettings
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Real LazyColumn recycling with synthetic content; no provider or user's conversations. */
class InlineProseRegressionDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var host: ComponentActivity
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private var enabled by mutableStateOf(true)
    private var dark by mutableStateOf(false)
    private var scale by mutableStateOf(1f)
    private var mode by mutableStateOf(MarkdownRenderMode.STANDARD)
    private var symbolCases by mutableStateOf(false)
    private var opened: String? = null
    private fun sample(i: Int): String = if (symbolCases) symbolSample(i) else """
        ### 段落 $i
        正文开始 <ruby>香<rt>hoeng1</rt></ruby><ruby>港<rt>gong2</rt></ruby>，`<ruby>漢<rt>かん</rt></ruby>`，/t͡ʃ/，`\(x_i^2+\frac{1}{2}\)` 后文未变。[注音参考](https://example.test/reference)

        - [x] **完成** ~~删除线~~ [链接](https://example.org)
        - 熟字训：<ruby>今日<rt>きょう</rt></ruby>は<ruby>大人<rt>おとな</rt></ruby>の<ruby>時間<rt>じかん</rt></ruby>です。
        - 未知命令回退：\(\notARealMacro{A}\)

        | 项目 | 值 |
        | --- | --- |
        | Ruby | <ruby>語<rt>ご</rt></ruby> |
        | IPA | /ˈkæt/ |
    """.trimIndent()

    private fun symbolSample(i: Int) = """
        ### 符号段落 $i → 普通标题
        符号正文 → ← ⇒ ⇔ ⟶ ➜ ≤ ≥ ≠ ∞；价格 ${'$'}5，方向 ${'$'}\rightarrow${'$'}，预算 ${'$'}10；正常后文。

        <mark>标记 <u>下划线</u> <ruby>字<rt>zì</rt></ruby> ${'$'}A\to B${'$'}</mark>；**粗体→** *斜体←* ~~删除线⇒~~ H<sub>2</sub>O x<sup>2</sup> <kbd>Ctrl →</kbd>。

        - [x] 完成→保留任务列表
        - 普通→箭头 /t͡ʃ/ <ruby>語<rt>ご</rt></ruby>

        > 引用文字 → 不转换整段；显式公式 ${'$'}x+1${'$'} 后文。

        | 类型 | 文字 |
        | --- | --- |
        | 符号 | → ⇔ ≤ ∞ |
        | 公式 | 前 ${'$'}A\to B${'$'} 后 |
        | 原样 | <ruby>字<rt>zì</rt></ruby> |
    """.trimIndent()

    @Before fun launch() {
        check(instrumentation.targetContext.packageName.endsWith(".citationqa"))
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
            CompositionLocalProvider(LocalSettings provides Settings(displaySetting = DisplaySetting(
                enableLatexRendering = enabled,
                linguisticRendering = LinguisticRenderingSettings(ipa = enabled, ruby = enabled, literary = enabled))),
                LocalDensity provides Density(density.density, scale),
                LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened = uri } }) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    Surface { LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp).testTag("prose-list")) {
                        items((0..31).toList(), key = { it }) { i -> MarkdownBlock(sample(i), renderMode = mode, modifier = Modifier.testTag("prose-$i")) }
                    } }
                }
            }
        } }
    }

    private fun assertNoBrowserOrLoadButton() {
        compose.waitForIdle()
        compose.onAllNodesWithText("加载图形").assertCountEquals(0)
        var count = 0
        instrumentation.runOnMainSync {
            fun visit(view: android.view.View) {
                if (view is WebView) count++
                if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            visit(host.window.decorView)
        }
        assertEquals("Text annotations must not allocate inline WebViews", 0, count)
    }

    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    @Test fun annotatedGfmSurvivesRecyclingBothRolesThemesAndRawFallback() {
        for (isDark in listOf(false, true)) for (role in MarkdownRenderMode.entries) {
            compose.runOnIdle { dark = isDark; mode = role; scale = if (isDark) 1.6f else 1f; enabled = true; opened = null }
            for (index in listOf(0, 6, 12, 31, 24, 18, 9, 0)) {
                compose.onNodeWithTag("prose-list").performScrollToIndex(index)
                compose.waitUntil(15000) { compose.onAllNodesWithText("正文开始", substring = true).fetchSemanticsNodes().isNotEmpty() }
                assertNoBrowserOrLoadButton()
                compose.onNodeWithTag("prose-list").performTouchInput { swipeUp(durationMillis = 100); swipeDown(durationMillis = 100) }
                assertNoBrowserOrLoadButton()
            }
            compose.onNodeWithTag("prose-list").performScrollToIndex(0)
            compose.waitForIdle()
            assertNull("Rendering must not open links", opened)
            val paragraph = compose.onAllNodesWithText("正文开始", substring = true).onFirst()
            val layouts = mutableListOf<TextLayoutResult>()
            paragraph.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.first()
            val ipaOffset = layout.layoutInput.text.text.indexOf("/t͡ʃ/")
            assertTrue(ipaOffset >= 0)
            assertEquals("Short IPA with delimiters must stay on one line", layout.getLineForOffset(ipaOffset),
                layout.getLineForOffset(ipaOffset + "/t͡ʃ/".length - 1))
            val offset = layout.layoutInput.text.text.indexOf("注音参考")
            assertTrue(offset >= 0)
            paragraph.performTouchInput { click(layout.getBoundingBox(offset).center) }
            compose.waitUntil(5000) { opened == "https://example.test/reference" }
            val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "inline-prose-qa").apply { mkdirs() }
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try { File(directory, "${role.name}-$isDark.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            finally { bitmap.recycle() }
            compose.runOnIdle { enabled = false }
            compose.waitUntil(15000) { compose.onAllNodesWithText("<ruby>漢<rt>かん</rt></ruby>", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodesWithText("\\(x_i^2+\\frac{1}{2}\\)", substring = true).onFirst().assertExists()
            assertNoBrowserOrLoadButton()
        }
    }

    @Test fun arrowsCurrenciesAndTypographyStayLocalDuringScrolling() {
        for (isDark in listOf(false, true)) for (role in MarkdownRenderMode.entries) {
            compose.runOnIdle {
                symbolCases = true; dark = isDark; mode = role; scale = if (isDark) 1.6f else 1f; enabled = true
            }
            for (index in listOf(0, 8, 16, 31, 16, 0)) {
                compose.onNodeWithTag("prose-list").performScrollToIndex(index)
                compose.waitUntil(15000) { compose.onAllNodesWithText("符号正文", substring = true).fetchSemanticsNodes().isNotEmpty() }
                val paragraph = compose.onAllNodesWithText("符号正文", substring = true).onFirst()
                val layouts = mutableListOf<TextLayoutResult>()
                paragraph.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val value = layouts.first().layoutInput.text
                assertTrue(value.text, value.text.contains("价格 ${'$'}5"))
                assertTrue(value.text, value.text.contains("预算 ${'$'}10"))
                for (placeholder in value.getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, value.length)) {
                    val replaced = value.text.substring(placeholder.start, placeholder.end)
                    assertFalse(replaced, replaced.contains("正文") || replaced.contains("价格") || replaced.contains("预算"))
                }
                assertNoBrowserOrLoadButton()
                compose.onNodeWithTag("prose-list").performTouchInput { swipeUp(durationMillis = 100); swipeDown(durationMillis = 100) }
                assertNoBrowserOrLoadButton()
            }
            compose.onNodeWithTag("prose-list").performScrollToIndex(0)
            compose.waitForIdle()
            val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "inline-prose-qa").apply { mkdirs() }
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try { File(directory, "symbols-${role.name}-$isDark.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            finally { bitmap.recycle() }
            compose.runOnIdle { enabled = false }
            compose.waitUntil(15000) { compose.onAllNodesWithText("${'$'}\\rightarrow${'$'}", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertNoBrowserOrLoadButton()
        }
    }
}
