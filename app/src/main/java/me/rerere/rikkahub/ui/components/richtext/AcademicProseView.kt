package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.render.LinguisticRenderingSettings
import me.rerere.rikkahub.data.render.RegionalFontPreferences
import me.rerere.rikkahub.ui.components.ui.LocalExportContext
import me.rerere.rikkahub.ui.components.webview.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.utils.toCssHex
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

// WebView invokes annotated methods reflectively; the declaring class must be public on the JVM.
internal class ProseHeightBridge(
    private val update: (Float) -> Unit,
    private val interaction: (String, String, Rect) -> Unit = { _, _, _ -> },
) {
    @Volatile var active = true
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    @android.webkit.JavascriptInterface fun resized(value: Float) {
        if (value.isFinite() && value in 1f..24000f) handler.post { if (active) update(value) }
    }
    private fun dispatch(kind: String, value: String, left: Float, top: Float, width: Float, height: Float) {
        if (value.length !in 1..(MAX_PROSE_FRAGMENT * 4) ||
            listOf(left, top, width, height).any { !it.isFinite() || kotlin.math.abs(it) > 100000f } ||
            width <= 0f || height <= 0f) return
        handler.post { if (active) interaction(kind, value, Rect(left, top, left + width, top + height)) }
    }
    @android.webkit.JavascriptInterface fun note(value: String, left: Float, top: Float, width: Float, height: Float) =
        dispatch("note", value, left, top, width, height)
    @android.webkit.JavascriptInterface fun citation(value: String, left: Float, top: Float, width: Float, height: Float) =
        dispatch("citation", value, left, top, width, height)
}

internal fun buildAcademicProsePage(
    nodes: List<Node>, settings: LinguisticRenderingSettings, math: Boolean,
    colors: ColorScheme, foreground: Color = colors.onSurface, fontSize: Float = 16f,
    preserveLines: Boolean = false, fontWeight: Int = 400, decorations: ChatInlineOptions = ChatInlineOptions(),
    quoteColor: Color = colors.primary,
    chatFont: me.rerere.rikkahub.data.datastore.ChatFontFamily = me.rerere.rikkahub.data.datastore.ChatFontFamily.DEFAULT,
    bundledEmoji: Boolean = true,
    regionalFonts: RegionalFontPreferences = RegionalFontPreferences(),
    appLanguageTag: String = "",
): String {
    val markup = academicProseHtml(nodes, settings, math, decorations, regionalFonts, appLanguageTag)
    return buildAcademicProseMarkupPage(markup, colors, foreground, fontSize, preserveLines, fontWeight, quoteColor, chatFont, bundledEmoji, regionalFonts, appLanguageTag)
}

/** Call only with HTML already rebuilt by academicProseHtml / academicNotePreview. */
internal fun buildAcademicProseMarkupPage(
    markup: String, colors: ColorScheme, foreground: Color = colors.onSurface, fontSize: Float = 16f,
    preserveLines: Boolean = false, fontWeight: Int = 400, quoteColor: Color = colors.primary,
    chatFont: me.rerere.rikkahub.data.datastore.ChatFontFamily = me.rerere.rikkahub.data.datastore.ChatFontFamily.DEFAULT,
    bundledEmoji: Boolean = true,
    regionalFonts: RegionalFontPreferences = RegionalFontPreferences(),
    appLanguageTag: String = "",
): String {
    val assets = "$WEB_VIEW_ASSET_URL/html/renderers"
    val size = fontSize.takeIf { it.isFinite() }?.coerceIn(8f, 96f) ?: 16f
    return """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="rikkahub-preview" content="academic-prose-v1">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src $assets/; style-src 'unsafe-inline' $assets/; font-src $assets/; img-src data:; connect-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'">
        <link rel="stylesheet" href="$assets/katex.min.css"><link rel="stylesheet" href="$assets/academic-prose.css"><link rel="stylesheet" href="$assets/symbols-v1.css"><link rel="stylesheet" href="$assets/local-fonts-v1.css">
        <style>:root{--fg:${foreground.toCssHex()};--bg:${colors.surface.toCssHex()};--accent:${colors.primary.toCssHex()};--quote:${quoteColor.toCssHex()};--panel:${colors.surfaceContainerHigh.toCssHex()};font-size:${size}px;font-weight:${fontWeight.coerceIn(100, 900)}}
        #academic{white-space:${if (preserveLines) "pre-wrap" else "normal"};font-family:${chatFont.toProseCssFont()};--rikka-prose-font:${chatFont.toProseCssFont()}}</style>
        </head><body data-bundled-emoji="$bundledEmoji"><article id="academic">$markup</article>
        <script src="$assets/katex.min.js"></script><script src="$assets/mhchem.min.js"></script>
        <script src="$assets/symbols-data-v1.js"></script><script src="$assets/symbols-v1.js"></script>
        <script src="$assets/local-font-catalog-v1.js"></script><script src="$assets/local-font-metrics-v1.js"></script>
        <script src="$assets/linguistics-v1.js"></script><script src="$assets/academic-prose.js"></script>
        <script src="$assets/quote-glyphs-v1.js"></script></body></html>
    """.trimIndent()
}

@Composable
internal fun AcademicProse(nodes: List<Node>, modifier: Modifier = Modifier, onClickCitation: (String) -> Unit = {}) {
    val display = LocalSettings.current.displaySetting
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    val textColor = style.color.takeUnless { it == Color.Unspecified } ?: LocalContentColor.current
    val fontSize = style.fontSize.takeIf { it != androidx.compose.ui.unit.TextUnit.Unspecified } ?: 16.sp
    val cssFontSize = with(density) { fontSize.toPx() / density.density }
    val preserve = LocalPreserveSoftLineBreaks.current
    val decorations = LocalChatInlineOptions.current
    val quoteColor = me.rerere.rikkahub.ui.theme.chatQuoteAccent(colors.primary,
        LocalTextSurfaceBackgrounds.current ?: listOf(colors.surface), textColor)
    val markup = nodes.joinToString("") { it.outerHtml() }
    val localFonts by me.rerere.rikkahub.data.render.LocalFontStyles.registryUpdates.collectAsState()
    val appLanguageTag = me.rerere.rikkahub.ui.hooks.currentAppLocale().toLanguageTag()
    val regionalFonts = remember(display.regionalFontZhHans, display.regionalFontZhHant, display.regionalFontJapanese) {
        RegionalFontPreferences(display.regionalFontZhHans, display.regionalFontZhHant, display.regionalFontJapanese)
    }
    val native = remember(markup, display.linguisticRendering, display.enableLatexRendering, localFonts, regionalFonts, appLanguageTag) {
        nativeAcademicMarkup(academicProseHtml(nodes, display.linguisticRendering, display.enableLatexRendering,
            regionalFonts = regionalFonts, appLanguageTag = appLanguageTag))
    }
    if (native != null) {
        NativeAcademicProse(native, modifier, onClickCitation)
        return
    }
    val html = remember(markup, display.linguisticRendering, display.enableLatexRendering, display.chatFontFamily, display.useBundledEmoji, colors, textColor, cssFontSize, preserve, style.fontWeight, decorations, quoteColor, localFonts, regionalFonts, appLanguageTag) {
        buildAcademicProsePage(nodes, display.linguisticRendering, display.enableLatexRendering, colors, textColor, cssFontSize, preserve,
            style.fontWeight?.weight ?: 400, decorations, quoteColor, display.chatFontFamily, display.useBundledEmoji, regionalFonts, appLanguageTag)
    }
    AcademicProsePage(html, modifier, onClickCitation)
}

@Composable
internal fun AcademicProsePage(html: String, modifier: Modifier = Modifier, onClickCitation: (String) -> Unit = {}) {
    val density = LocalDensity.current
    val exporting = LocalExportContext.current
    val uriHandler = LocalUriHandler.current
    val appLanguageTag = me.rerere.rikkahub.ui.hooks.currentAppLocale().toLanguageTag()
    val citationPreview by rememberUpdatedState(LocalCitationPreviewAction.current)
    val clickCitation by rememberUpdatedState(onClickCitation)
    val display by rememberUpdatedState(LocalSettings.current.displaySetting)
    val colors = MaterialTheme.colorScheme
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val screenOrigin = remember { mutableStateOf(Offset.Unspecified) }
    val screenScale = remember { mutableStateOf(Offset(1f, 1f)) }
    var selectedNote by remember(html) { mutableStateOf<Pair<AcademicNotePreview, Rect>?>(null) }
    // Remember measured height across theme reloads and streaming updates.
    var height by remember { mutableStateOf(48.dp) }
    val bridge = remember(html, density.density) {
        ProseHeightBridge(update = { value -> height = value.coerceIn(24f, 6000f).dp }, interaction = { kind, value, rect ->
            val scale = density.density
            val anchor = Rect(bounds.left + rect.left * scale, bounds.top + rect.top * scale,
                bounds.left + rect.right * scale, bounds.top + rect.bottom * scale)
            if (kind == "citation") {
                if (citationPreview?.invoke(value, anchor) != true) clickCitation(value)
            } else academicNotePreview(value, display.linguisticRendering, display.enableLatexRendering)?.let {
                selectedNote = it to anchor
            }
        })
    }
    DisposableEffect(bridge) { onDispose { bridge.active = false } }
    val state = rememberWebViewState(html, baseUrl = WEB_VIEW_BASE_URL, interfaces = mapOf("RikkaProse" to bridge), settings = {
        blockNetworkLoads = true; allowContentAccess = false; allowFileAccess = false
        domStorageEnabled = false; builtInZoomControls = false; displayZoomControls = false
        textZoom = 100; useWideViewPort = true; loadWithOverviewMode = false
    })
    WebQuoteColoring(state.webView, state.isLoading, screenOrigin, screenScale)
    LaunchedEffect(state.webView, state.isLoading, html, density) {
        val view = state.webView ?: return@LaunchedEffect
        if (state.isLoading || exporting) return@LaunchedEffect
        val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val value = withTimeoutOrNull(1000) { suspendCancellableCoroutine<String> { continuation ->
                view.evaluateJavascript("window.__rikkaRenderStatus==='ready'?Math.ceil(document.getElementById('academic').getBoundingClientRect().height):0") {
                    if (continuation.isActive) continuation.resumeWith(Result.success(it))
                }
            } }?.toFloatOrNull() ?: 0f
            if (value.isFinite() && value > 0f) {
                height = value.coerceIn(24f, 6000f).dp
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(100)
        }
    }
    WebView(state, modifier.fillMaxWidth().onGloballyPositioned {
        bounds = it.boundsInWindow(); screenOrigin.value = it.positionOnScreen()
        screenScale.value = me.rerere.rikkahub.ui.components.ui.glassScreenScale(screenOrigin.value,
            it.localToScreen(Offset(it.size.width.toFloat(), 0f)), it.localToScreen(Offset(0f, it.size.height.toFloat())), it.size)
    }.testTag("academic-prose"), deferUntilVisible = !exporting,
        preferParentVerticalScroll = true, transparentBackground = true, nativeZoomEnabled = false,
        previewHeight = height, onNavigate = { url ->
            if (url.startsWith("rikka-citation:")) onClickCitation(url.removePrefix("rikka-citation:"))
            else me.rerere.rikkahub.utils.webLinkUrl(url)?.let(uriHandler::openUri)
        })
    selectedNote?.let { (note, anchor) ->
        ReferenceBubble(anchor, note.title, onDismiss = { selectedNote = null }) {
            val noteHtml = remember(note, colors, display.chatFontFamily, display.useBundledEmoji,
                display.regionalFontZhHans, display.regionalFontZhHant, display.regionalFontJapanese, appLanguageTag) {
                buildAcademicProseMarkupPage(note.markup, colors, chatFont = display.chatFontFamily,
                    bundledEmoji = display.useBundledEmoji,
                    regionalFonts = RegionalFontPreferences(display.regionalFontZhHans, display.regionalFontZhHant, display.regionalFontJapanese),
                    appLanguageTag = appLanguageTag)
            }
            AcademicProsePage(noteHtml, onClickCitation = onClickCitation)
        }
    }
}
