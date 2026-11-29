package me.rerere.rikkahub

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Spanned
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.text.EmojiSpan
import androidx.test.platform.app.InstrumentationRegistry
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.components.richtext.LinkText
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.TextAvatar
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.theme.ChatFontProvider
import me.rerere.rikkahub.ui.theme.rememberChatFontFamily
import me.rerere.rikkahub.utils.avatarInitial
import org.junit.*
import org.junit.Assert.*
import java.io.File

class SymbolTypographyDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var host: ComponentActivity

    @Before fun launch() {
        check(instrumentation.targetContext.packageName.endsWith(".citationqa"))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W -f 0x10008000 -n ${instrumentation.targetContext.packageName}/androidx.activity.ComponentActivity"
        )).use { it.readBytes() }
        val until = android.os.SystemClock.elapsedRealtime() + 15000
        while (!::host.isInitialized && android.os.SystemClock.elapsedRealtime() < until) {
            instrumentation.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<ComponentActivity>().firstOrNull()?.let { host = it }
            }
            Thread.sleep(100)
        }
        check(::host.isInitialized)
        compose.waitUntil(15000) { EmojiCompat.isConfigured() && EmojiCompat.get().loadState == EmojiCompat.LOAD_STATE_SUCCEEDED }
    }

    @After fun close() { if (::host.isInitialized) instrumentation.runOnMainSync { host.finish() } }

    private fun waitForAcademicFonts(dark: Boolean, bundled: Boolean, handwriting: Boolean) {
        compose.waitUntil(15000) {
            compose.waitForIdle()
            val views = mutableListOf<android.webkit.WebView>()
            instrumentation.runOnMainSync {
                fun visit(view: android.view.View) {
                    if (view is android.webkit.WebView && view.isShown) views += view
                    if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
                }
                visit(host.window.decorView)
            }
            views.any { view ->
                val latch = java.util.concurrent.CountDownLatch(1)
                var ready = false
                instrumentation.runOnMainSync {
                    view.evaluateJavascript("""
                        window.__rikkaRenderStatus==='ready' && document.fonts.status==='loaded' &&
                        document.body.dataset.bundledEmoji==='$bundled' &&
                        getComputedStyle(document.getElementById('academic')).fontFamily.includes('RikkaCaveat')===$handwriting &&
                        document.getElementById('academic').textContent.includes('🫫') &&
                        (document.querySelectorAll('.symbol-emoji').length>0)===$bundled
                    """.trimIndent()) { ready = it == "true"; latch.countDown() }
                }
                check(latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
                ready
            }
        }
    }

    @Test fun latestEmojiMetadataAndMathematicalGlyphsLoadOffline() {
        val emoji = EmojiCompat.get()
        for (sequence in listOf("🫫", "🫹🏽", "👩🏽‍💻", "👨‍👩‍👧‍👦", "🇨🇳", "1️⃣")) {
            val processed = emoji.process(sequence) as Spanned
            val spans = processed.getSpans(0, processed.length, EmojiSpan::class.java)
            assertEquals(sequence, 1, spans.size)
            assertEquals(0, processed.getSpanStart(spans.single()))
            assertEquals(sequence.length, processed.getSpanEnd(spans.single()))
            assertEquals(sequence, avatarInitial(sequence + "Suffix"))
        }
        val catalog = me.rerere.rikkahub.utils.EmojiUtils.loadEmoji(instrumentation.targetContext)
        catalog.categories.filter { it.name != "Component" }.flatMap { it.subCategories }.flatMap { it.emojis }.forEach { entry ->
            val processed = emoji.process(entry.emoji)
            val spans = (processed as? Spanned)?.getSpans(0, processed.length, EmojiSpan::class.java).orEmpty()
            assertEquals("Catalog/metadata mismatch: ${entry.name}", 1, spans.size)
        }
        assertEquals("𝓐", avatarInitial("𝓐rt"))
        assertEquals("É", avatarInitial("élan"))
        val paint = Paint().apply { typeface = Typeface.createFromAsset(instrumentation.targetContext.assets,
            "html/renderers/fonts/NotoSansMath-Regular.ttf") }
        for (symbol in listOf("𝓐", "𝒜", "𝔄", "𝔸", "ℬ", "ℌ", "ℝ")) assertTrue(symbol, paint.hasGlyph(symbol))
        val systemPaint = Paint().apply { typeface = Typeface.DEFAULT }
        val fallbackPaint = Paint().apply { typeface = Typeface.createFromAsset(instrumentation.targetContext.assets,
            "html/renderers/fonts/NotoColorEmoji-emojicompat.ttf") }
        val report = mutableListOf<String>()
        for (sequence in listOf("🫫", "🫹🏽", "😀", "👩🏽‍💻", "🇨🇳")) {
            assertTrue("Bundled fallback must contain $sequence", fallbackPaint.hasGlyph(sequence))
            report += "$sequence system=${systemPaint.hasGlyph(sequence)} fallback=${fallbackPaint.hasGlyph(sequence)}"
        }
        File(instrumentation.targetContext.getExternalFilesDir(null), "symbol-typography-qa").apply { mkdirs() }
            .resolve("glyph-coverage.txt").writeText(report.joinToString("\n"))
    }

    @Test fun choicesKeepNativeTextAndAcademicProseReadableInBothThemes() {
        var dark by mutableStateOf(false)
        var family by mutableStateOf(ChatFontFamily.DEFAULT)
        var bundled by mutableStateOf(true)
        var fallbackFont: androidx.compose.ui.text.font.FontFamily? = null
        val text = "Unicode: 𝓐 𝒜 𝔄 𝔸 ℬ ℌ ℝ · 🫫 🫹🏽 👩🏽‍💻 🇨🇳 ❤️"
        compose.runOnUiThread { host.setContent {
            val display = DisplaySetting(chatFontFamily = family, useBundledEmoji = bundled)
            CompositionLocalProvider(LocalSettings provides Settings(displaySetting = display)) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                    ChatFontProvider(display) {
                        fallbackFont = me.rerere.rikkahub.ui.theme.rememberSymbolFonts().emoji
                        val font = rememberChatFontFamily(display)
                        Surface { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextAvatar("𝓐rt"); TextAvatar("👩🏽‍💻 Developer")
                            LinkText(AnnotatedString(text), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = font))
                            LinkText(AnnotatedString("Caveat: Beautiful art, Café · 中文保持原文"), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = font))
                            MarkdownBlock("正文 <ruby>漢<rt>かん</rt></ruby> 𝓐 🫫。\n\n`𝓐 🫫 source`", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = font))
                        } }
                    }
                }
            }
        } }
        for (isDark in listOf(false, true)) for (font in listOf(ChatFontFamily.DEFAULT, ChatFontFamily.HANDWRITING)) for (emoji in listOf(true, false)) {
            compose.runOnIdle { dark = isDark; family = font; bundled = emoji }
            compose.onNodeWithText(text).assertIsDisplayed()
            if (!emoji) {
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                compose.onNodeWithText(text).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val annotated = layouts.single().layoutInput.text
                assertEquals(text, annotated.text)
                for (sequence in listOf("🫫", "🫹🏽", "👩🏽‍💻", "🇨🇳", "❤️")) {
                    val start = text.indexOf(sequence)
                    val replaced = annotated.spanStyles.any { it.start == start && it.end == start + sequence.length && it.item.fontFamily == fallbackFont }
                    assertEquals("System glyph/fallback mismatch: $sequence", !me.rerere.rikkahub.ui.theme.hasSystemEmojiGlyph(sequence), replaced)
                }
            }
            waitForAcademicFonts(isDark, emoji, font == ChatFontFamily.HANDWRITING)
            compose.waitForIdle(); Thread.sleep(250)
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            val folder = File(instrumentation.targetContext.getExternalFilesDir(null), "symbol-typography-qa").apply { mkdirs() }
            try { File(folder, "${isDark}-${font.name}-$emoji.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            finally { bitmap.recycle() }
        }
    }

    @Test fun pickerLoadsOffMainThreadAndSearchesAcrossCategoriesWithToneSelection() {
        var selected = ""
        compose.runOnUiThread { host.setContent {
            CompositionLocalProvider(LocalSettings provides Settings()) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface { me.rerere.rikkahub.ui.components.ui.EmojiPicker(onEmojiSelected = { selected = it.emoji }, height = 480) }
                }
            }
        } }
        compose.waitUntil(15000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("cracking face")
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("cracking face").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("cracking face").assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextClearance()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("flag: China")
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("flag: China").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("flag: China").performClick()
        compose.runOnIdle { assertEquals("🇨🇳", selected) }
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextClearance()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("index pointing up")
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("index pointing up").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("index pointing up").performTouchInput { longClick() }
        compose.onNodeWithText("☝🏽").performClick()
        compose.runOnIdle { assertEquals("☝🏽", selected) }
    }
}
