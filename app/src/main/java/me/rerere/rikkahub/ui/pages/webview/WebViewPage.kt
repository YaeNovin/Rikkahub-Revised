package me.rerere.rikkahub.ui.pages.webview

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.Bug01
import me.rerere.hugeicons.stroke.Earth
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.ZoomInArea
import me.rerere.hugeicons.stroke.ZoomOutArea
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import me.rerere.rikkahub.ui.components.ui.AppearanceDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.components.ui.AppearanceModalBottomSheet as ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import me.rerere.rikkahub.ui.components.ui.TopAppBar
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.isGlobalBackgroundActive
import me.rerere.rikkahub.data.datastore.isFullscreenPreviewBackgroundActive
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.components.ui.GlobalAppBackground
import me.rerere.rikkahub.ui.components.ui.LocalGlassBackdrop
import me.rerere.rikkahub.ui.components.ui.LocalAppearanceBackground
import me.rerere.rikkahub.ui.components.ui.AppearanceBackgroundSpec
import me.rerere.rikkahub.ui.components.ui.IsolatedAppearanceSurface
import me.rerere.rikkahub.ui.components.richtext.previewBackgroundForeground
import me.rerere.rikkahub.ui.components.richtext.previewBackgroundScript
import me.rerere.rikkahub.ui.context.LocalGlobalBackgroundActive
import me.rerere.rikkahub.ui.context.LocalPageSurfaceStyle
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.LocalBackgroundBaseColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.View
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.webview.WEB_VIEW_BASE_URL
import me.rerere.rikkahub.ui.components.webview.WebView
import me.rerere.rikkahub.ui.components.webview.WebViewContentCache
import me.rerere.rikkahub.ui.components.webview.rememberWebViewState
import me.rerere.rikkahub.ui.theme.JetbrainsMono
import org.jsoup.Jsoup

private const val FULLSCREEN_PREVIEW_STYLE_ID = "rikkahub-fullscreen-preview-style"
private const val FULLSCREEN_PREVIEW_BODY_CLASS = "rikkahub-fullscreen-preview"
private const val READONLY_TERMINAL_SELECTOR = "meta[name=rikkahub-preview][content=terminal-readonly]"
private const val MUSIC_SCORE_SELECTOR = "meta[name=rikkahub-preview][content=music-score]"
private const val LINGUISTIC_SELECTOR = "meta[name=rikkahub-preview][content=linguistic-v1]"
private const val SCIENTIFIC_SELECTOR = "meta[name=rikkahub-preview][content=scientific-v1]"
private const val TRACERY_SELECTOR = "meta[name=rikkahub-preview][content=tracery-v1]"
private const val ENTERTAINMENT_SELECTOR = "meta[name=rikkahub-preview][content=entertainment-v1]"

internal fun isEntertainmentPreview(content: String): Boolean =
    content.contains("entertainment-v1") && Jsoup.parse(content).head().selectFirst(ENTERTAINMENT_SELECTOR) != null

internal fun isTraceryPreview(content: String): Boolean =
    content.contains("tracery-v1") && Jsoup.parse(content).head().selectFirst(TRACERY_SELECTOR) != null

internal fun isScientificPreview(content: String): Boolean =
    content.contains("scientific-v1") && Jsoup.parse(content).head().selectFirst(SCIENTIFIC_SELECTOR) != null

/** Text/score pages use WebView zoom. Image cameras and data engines own their scale. */
internal fun previewUsesNativeZoom(content: String): Boolean = when {
    me.rerere.rikkahub.ui.components.richtext.isGeometryPreview(content) || isScientificPreview(content) -> false
    isEntertainmentPreview(content) -> Jsoup.parse(content).body().attr("data-entertainment-kind") != "astrology"
    isReadonlyTerminalPreview(content) || isTraceryPreview(content) || isLinguisticPreview(content) || isMusicScorePreview(content) -> true
    me.rerere.rikkahub.ui.components.richtext.isStaticHtmlPreview(content) -> Jsoup.parse(content).body().selectFirst("svg,canvas,img") == null
    else -> false
}

internal fun isLinguisticPreview(content: String): Boolean =
    content.contains("linguistic-v1") && Jsoup.parse(content).head().selectFirst(LINGUISTIC_SELECTOR) != null

internal fun isReadonlyTerminalPreview(content: String): Boolean =
    content.contains("terminal-readonly") && Jsoup.parse(content).head().selectFirst(READONLY_TERMINAL_SELECTOR) != null

internal fun isMusicScorePreview(content: String): Boolean =
    content.contains("music-score") && Jsoup.parse(content).head().selectFirst(MUSIC_SCORE_SELECTOR) != null

internal fun previewSupportsGlobalBackground(content: String): Boolean =
    !isEntertainmentPreview(content) && !isTraceryPreview(content) && !isScientificPreview(content) && !isReadonlyTerminalPreview(content) && !isMusicScorePreview(content) && (!me.rerere.rikkahub.ui.components.richtext.isGeometryPreview(content) ||
        me.rerere.rikkahub.ui.components.richtext.isDecorativeGeometryPreview(content))

internal fun prepareFullscreenPreviewHtml(content: String, useGlobalBackground: Boolean = false): String {
    if (content.isBlank()) return content
    val document = Jsoup.parse(content)
    if (document.head().selectFirst(ENTERTAINMENT_SELECTOR) != null) {
        document.outputSettings().prettyPrint(false)
        document.body().attr("data-scientific-fullscreen", "true")
        return document.outerHtml()
    }
    if (document.head().selectFirst(TRACERY_SELECTOR) != null) {
        document.outputSettings().prettyPrint(false)
        document.body().attr("data-tracery-fullscreen", "true")
        return document.outerHtml()
    }
    if (document.head().selectFirst(SCIENTIFIC_SELECTOR) != null) {
        document.outputSettings().prettyPrint(false)
        document.body().attr("data-scientific-fullscreen", "true")
        return document.outerHtml()
    }
    // Natural text selection, Ruby layout and ordered arcs own their scroll surfaces.
    if (document.head().selectFirst(LINGUISTIC_SELECTOR) != null) {
        document.outputSettings().prettyPrint(false)
        document.body().attr("data-linguistic-fullscreen", "true")
        return document.outerHtml()
    }
    // A read-only terminal fits its own viewport and allows only fixed local scripts.
    // Diagram pan scripts and flex layouts would conflict with its scrolling text grid.
    if (document.head().selectFirst(READONLY_TERMINAL_SELECTOR) != null) {
        document.outputSettings().prettyPrint(false)
        document.body().attr("data-embedded", "false")
        return document.outerHtml()
    }
    if (document.head().selectFirst(MUSIC_SCORE_SELECTOR) != null) {
        document.outputSettings().prettyPrint(false)
        document.body().attr("data-score-fullscreen", "")
        return document.outerHtml()
    }
    if (me.rerere.rikkahub.ui.components.richtext.isGeometryPreview(content))
        return me.rerere.rikkahub.ui.components.richtext.prepareGeometryFullscreenHtml(content, useGlobalBackground)
    document.outputSettings().prettyPrint(false)
    // Never infer executable dependencies from author HTML, including old markers.
    // Pre-policy cache entries are rejected by the cache namespace migration.
    document.body().addClass(FULLSCREEN_PREVIEW_BODY_CLASS)
    if (document.head().selectFirst("meta[name=viewport]") == null) {
        document.head().appendElement("meta").attr("name", "viewport")
            .attr("content", "width=device-width,initial-scale=1")
    }
    document.select("html,body").forEach {
        if (useGlobalBackground) it.addClass("rikka-preview-global-background") else it.removeClass("rikka-preview-global-background")
    }
    document.head().select("#$FULLSCREEN_PREVIEW_STYLE_ID,#rikkahub-fullscreen-background-style").remove()
    document.head().appendElement("style")
        .attr("id", FULLSCREEN_PREVIEW_STYLE_ID)
        .append(
            """
                html {
                    width: 100%;
                    height: 100%;
                    margin: 0;
                    overflow: auto !important;
                    touch-action: pan-x pan-y pinch-zoom;
                }
                body.$FULLSCREEN_PREVIEW_BODY_CLASS {
                    box-sizing: border-box;
                    width: 100%;
                    min-width: 100%;
                    min-height: 100%;
                    height: 100%;
                    margin: 0;
                    overflow: auto !important;
                    display: flex !important;
                    flex-direction: column !important;
                    touch-action: pan-x pan-y pinch-zoom;
                    -webkit-overflow-scrolling: touch;
                }
                body.$FULLSCREEN_PREVIEW_BODY_CLASS > :not(script):not(style):not(link):not([hidden]) {
                    flex: 0 0 auto;
                    margin: auto;
                }
                body.$FULLSCREEN_PREVIEW_BODY_CLASS > :not(script):not(style):not(link):not([hidden]) {
                    cursor: auto;
                }
                body.$FULLSCREEN_PREVIEW_BODY_CLASS > :not(script):not(style):not(link):not([hidden]):active {
                    cursor: grabbing;
                }
                #renderer, #diagram-container, #rikkahub-pan-scene {
                    width: 100%; min-height: 100%; overflow: visible !important;
                }
                #rikkahub-pan-scene { display: flex; flex-direction: column; justify-content: safe center; align-items: center; }
                #renderer.leaflet-container { overflow: hidden !important; touch-action: auto !important; }
            """.trimIndent(),
        )
    document.select("#rikkahub-fullscreen-pan-script,#rikkahub-fullscreen-background-script").remove()
    document.body().appendElement("script").attr("id", "rikkahub-fullscreen-pan-script").attr("src",
        "https://rikkahub.local/assets/html/fullscreen-pan.js")
    document.body().appendElement("script").attr("id", "rikkahub-fullscreen-background-script")
        .attr("src", "https://rikkahub.local/assets/html/fullscreen-background.js")
    document.head().appendElement("style").attr("id", "rikkahub-fullscreen-background-style").append(
        """
        html.rikka-preview-global-background, body.rikka-preview-global-background {
          background: transparent !important; background-color: transparent !important;
          background-image: none !important;
        }
        body.rikka-preview-global-background #renderer:not(.leaflet-container),
        body.rikka-preview-global-background #diagram-container { background: transparent !important; }
        body.rikka-preview-global-background #diagram-container .mermaid,
        body.rikka-preview-global-background #renderer:not(.leaflet-container) > svg,
        body.rikka-preview-global-background #renderer:not(.leaflet-container) > canvas {
          background-color: var(--rikka-preview-paper); border-radius: 8px;
        }
        """.trimIndent(),
    )
    return document.outerHtml()
}

@Composable
fun WebViewPage(url: String, contentId: String, onClose: (() -> Unit)? = null) {
    if (url.isNotEmpty()) {
        WebViewPageContent(url, contentId, onClose)
        return
    }
    val settings = LocalSettings.current
    val appearance = settings.advancedAppearanceSetting
    val active = settings.isFullscreenPreviewBackgroundActive()
    val baseScheme = LocalBackgroundBaseColorScheme.current ?: MaterialTheme.colorScheme
    val (scrimTop, scrimBottom) = me.rerere.rikkahub.ui.theme.backgroundImageScrim(
        me.rerere.rikkahub.ui.theme.LocalDarkMode.current,
    )
    val readability = me.rerere.rikkahub.ui.theme.rememberBackgroundReadability(
        appearance.globalBackground.takeIf { active }, appearance.globalBackgroundOpacity, false,
        overlayTopAlpha = scrimTop, overlayBottomAlpha = scrimBottom,
    )
    val spec = if (active) AppearanceBackgroundSpec(appearance.globalBackground,
        appearance.globalBackgroundOpacity, appearance.globalBackgroundBlurRadius,
        foreground = readability.foreground, readability = readability) else null
    // Preview and its menus belong to a separate window, not the assistant's background scope.
    CompositionLocalProvider(LocalAppearanceBackground provides spec,
        LocalGlobalBackgroundActive provides active, LocalPageSurfaceStyle provides appearance.pageSurfaceStyle,
        LocalGlassBackdrop provides null) {
        MaterialTheme(colorScheme = baseScheme) { WebViewPageContent(url, contentId, onClose) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebViewPageContent(url: String, contentId: String, onClose: (() -> Unit)?) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    val settingsStore: SettingsStore = koinInject()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val previewBackgroundEnabled = url.isEmpty() && settings.isFullscreenPreviewBackgroundActive()
    val baseScheme = LocalBackgroundBaseColorScheme.current ?: MaterialTheme.colorScheme
    val cached by produceState<Pair<String, Result<String>>?>(null, contentId, url) {
        if (url.isEmpty()) {
            val result = withContext(Dispatchers.IO) { runCatching {
                val html = WebViewContentCache.load(context.cacheDir, contentId)
                    ?: error("预览缓存已不存在，请返回聊天重新打开。")
                prepareFullscreenPreviewHtml(html, previewBackgroundEnabled)
            } }
            value = contentId to result
        }
    }
    val preview = cached?.takeIf { it.first == contentId }?.second
    val selfManagedPreview = remember(url, preview) {
        url.isEmpty() && (isReadonlyTerminalPreview(preview?.getOrNull().orEmpty()) ||
            isEntertainmentPreview(preview?.getOrNull().orEmpty()) ||
            isScientificPreview(preview?.getOrNull().orEmpty()) ||
            isTraceryPreview(preview?.getOrNull().orEmpty()) ||
            isLinguisticPreview(preview?.getOrNull().orEmpty()) ||
            isMusicScorePreview(preview?.getOrNull().orEmpty()) ||
            me.rerere.rikkahub.ui.components.richtext.isGeometryPreview(preview?.getOrNull().orEmpty()))
    }
    val geometryPreview = remember(url, preview) {
        url.isEmpty() && me.rerere.rikkahub.ui.components.richtext.isGeometryPreview(preview?.getOrNull().orEmpty())
    }
    val scientificPreview = remember(url, preview) {
        url.isEmpty() && (isScientificPreview(preview?.getOrNull().orEmpty()) ||
            isEntertainmentPreview(preview?.getOrNull().orEmpty()) && !previewUsesNativeZoom(preview?.getOrNull().orEmpty()))
    }
    val backgroundSupported = remember(url, preview) {
        url.isEmpty() && preview?.isSuccess == true && previewSupportsGlobalBackground(preview.getOrThrow())
    }
    val staticHtmlPreview = remember(url, preview) {
        url.isEmpty() && me.rerere.rikkahub.ui.components.richtext.isStaticHtmlPreview(preview?.getOrNull().orEmpty())
    }
    val nativePreviewZoom = remember(url, preview) {
        url.isNotEmpty() || previewUsesNativeZoom(preview?.getOrNull().orEmpty())
    }
    var scriptZoom by remember(contentId) { mutableStateOf(false) }
    var initialPageScale by remember(contentId) { mutableStateOf<Float?>(null) }
    val decorativeChrome = geometryPreview && backgroundSupported && previewBackgroundEnabled
    val chromeForeground = previewBackgroundForeground()
    val state = if (url.isNotEmpty()) {
        rememberWebViewState(
            url = url,
            settings = {
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
            })
    } else {
        val content = preview?.getOrNull().orEmpty()
        rememberWebViewState(
            data = content,
            baseUrl = WEB_VIEW_BASE_URL,
            mimeType = "text/html",
            settings = {
                blockNetworkLoads = selfManagedPreview || staticHtmlPreview
                if (selfManagedPreview || staticHtmlPreview) domStorageEnabled = false
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = !selfManagedPreview
            }
        )
    }

    var showDropdown by remember { mutableStateOf(false) }
    var showConsoleSheet by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    // Update CSS after loading too: AndroidView.update can run before the page defines the function.
    // Do not reload/rebuild the document when toggling; preserve pan, zoom and renderer state.
    LaunchedEffect(state.webView, state.loadGeneration, state.isLoading, previewBackgroundEnabled, backgroundSupported, chromeForeground) {
        if (backgroundSupported && !state.isLoading) state.webView?.evaluateJavascript(
            previewBackgroundScript(previewBackgroundEnabled, chromeForeground), null)
    }

    LaunchedEffect(state.webView, state.loadGeneration, state.isLoading) {
        val view = state.webView
        if (state.isLoading) { initialPageScale = null; scriptZoom = false }
        else if (view != null) {
            @Suppress("DEPRECATION")
            initialPageScale = view.scale
            view.evaluateJavascript("typeof window.rikkaZoomPan === 'function' && !window.rikkaHasZoomControls;") { ready -> scriptZoom = ready == "true" }
        }
    }

    BackHandler(onClose != null) { onClose?.invoke() }
    BackHandler(url.isNotEmpty() && state.canGoBack) {
        state.goBack()
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (url.isNotEmpty()) {
            TopAppBar(
                title = {
                    Text(
                        text = state.pageTitle?.takeIf { it.isNotEmpty() } ?: state.currentUrl
                        ?: "",
                        maxLines = 1,
                        style = MaterialTheme.typography.titleSmall
                    )
                },
                navigationIcon = {
                    BackButton(onClick = onClose)
                },
                actions = {
                    IconButton(onClick = { state.reload() }) {
                        Icon(
                            HugeIcons.Refresh01,
                            contentDescription = stringResource(R.string.webview_refresh),
                        )
                    }

                    IconButton(
                        onClick = { state.goForward() },
                        enabled = state.canGoForward
                    ) {
                        Icon(
                            HugeIcons.ArrowRight01,
                            contentDescription = stringResource(R.string.webview_forward),
                        )
                    }

                    val urlHandler = LocalUriHandler.current
                    IconButton(
                        onClick = { showDropdown = true }
                    ) {
                        Icon(
                            HugeIcons.MoreVertical,
                            contentDescription = stringResource(R.string.more_options),
                        )

                        DropdownMenu(
                            expanded = showDropdown,
                            onDismissRequest = { showDropdown = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.webview_open_in_browser)) },
                                leadingIcon = { Icon(HugeIcons.Earth, contentDescription = null) },
                                onClick = {
                                    showDropdown = false
                                    state.currentUrl?.let { url ->
                                        if (url.isNotBlank()) {
                                            urlHandler.openUri(url)
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.webview_console_logs)) },
                                leadingIcon = { Icon(HugeIcons.Bug01, contentDescription = null) },
                                onClick = {
                                    showDropdown = false
                                    showConsoleSheet = true
                                }
                            )
                        }
                    }
                }
            )
            }
        }
    ) {
        Box(Modifier.fillMaxSize().then(if (url.isEmpty()) Modifier.background(baseScheme.background.copy(alpha = 1f)) else Modifier)) {
        if (previewBackgroundEnabled && backgroundSupported) {
            // The preview is its own window; never register it as the chat's backdrop source.
            CompositionLocalProvider(LocalGlassBackdrop provides null) {
                MaterialTheme(colorScheme = baseScheme) { GlobalAppBackground(settings, Modifier.fillMaxSize()) }
            }
        }
        if (url.isEmpty() && preview == null) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(it))
        } else if (url.isEmpty() && preview?.isFailure == true) {
            Text("预览缓存无法读取，请返回聊天重新打开。", Modifier.padding(it).padding(16.dp))
        } else {
            WebView(
                state = state,
                transparentBackground = url.isEmpty(),
                nativeZoomEnabled = nativePreviewZoom,
                onUpdated = { view ->
                    if (backgroundSupported) view.evaluateJavascript(
                        previewBackgroundScript(previewBackgroundEnabled, chromeForeground),
                        null,
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(it)
                    .then(if (geometryPreview || scientificPreview) Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.union(WindowInsets.statusBarsIgnoringVisibility)
                            .union(WindowInsets.navigationBarsIgnoringVisibility).union(WindowInsets.displayCutout)
                    ).padding(bottom = 56.dp) else Modifier),
            )
        }
        if (url.isEmpty()) {
            val navigator = LocalNavController.current
            PreviewControlsSurface(
                inheritBackground = decorativeChrome,
                modifier = Modifier.align(Alignment.BottomEnd)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.End)
                    )
                    .padding(12.dp),
            ) {
            Row(Modifier.widthIn(max = (LocalConfiguration.current.screenWidthDp - 24).coerceAtLeast(120).dp)
                .horizontalScroll(rememberScrollState())) {
                CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides if (decorativeChrome)
                        androidx.compose.material3.LocalContentColor.current else baseScheme.onSurface,
                    androidx.compose.material3.LocalMinimumInteractiveComponentSize provides 40.dp,
                ) {
                    IconButton(onClick = onClose ?: { navigator.popBackStack() }, modifier = Modifier.size(40.dp)) {
                        Icon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back), modifier = Modifier.size(18.dp))
                    }
                    if (isMusicScorePreview(preview?.getOrNull().orEmpty())) me.rerere.rikkahub.ui.components.richtext.ScorePdfExportAction(state.webView)
                    if (nativePreviewZoom || scriptZoom) {
                        listOf(1.25f to HugeIcons.ZoomInArea, .8f to HugeIcons.ZoomOutArea).forEach { (factor, icon) ->
                            IconButton(enabled = !state.isLoading && state.webView != null, modifier = Modifier.size(40.dp), onClick = {
                                state.webView?.let { view ->
                                    if (nativePreviewZoom) view.zoomBy(factor)
                                    else view.evaluateJavascript("window.rikkaZoomPan && window.rikkaZoomPan($factor);", null)
                                }
                            }) { Icon(icon, if (factor > 1) "放大预览" else "缩小预览", modifier = Modifier.size(18.dp)) }
                        }
                    }
                    if (!selfManagedPreview || nativePreviewZoom) {
                        IconButton(
                            onClick = { state.webView?.let { view ->
                                if (nativePreviewZoom) {
                                    @Suppress("DEPRECATION")
                                    val currentScale = view.scale
                                    initialPageScale?.let { initial -> if (currentScale > 0) view.zoomBy(initial / currentScale) }
                                    view.scrollTo(0, 0)
                                }
                                view.evaluateJavascript("window.rikkaResetPan && window.rikkaResetPan();", null)
                            } },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(HugeIcons.Refresh01, contentDescription = "重置视图", modifier = Modifier.size(18.dp))
                        }
                    }
                    me.rerere.rikkahub.ui.components.richtext.GraphSnapshotAction(state.webView, Modifier.size(40.dp))
                    if (backgroundSupported) {
                        androidx.compose.material3.IconToggleButton(
                            checked = settings.advancedAppearanceSetting.applyGlobalBackgroundToFullscreenPreview,
                            enabled = settings.isGlobalBackgroundActive(),
                            modifier = Modifier.size(40.dp),
                            onCheckedChange = { enabled -> scope.launch {
                                try { settingsStore.updateAdvancedAppearance { it.copy(applyGlobalBackgroundToFullscreenPreview = enabled) } }
                                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                catch (_: Exception) { toaster.show("预览背景设置保存失败，请重试", type = com.dokar.sonner.ToastType.Error) }
                            } },
                        ) {
                            Icon(HugeIcons.View, modifier = Modifier.size(18.dp),
                                contentDescription = stringResource(if (settings.advancedAppearanceSetting.applyGlobalBackgroundToFullscreenPreview)
                                    R.string.webview_preview_background_disable else R.string.webview_preview_background_enable))
                        }
                    }
                    IconButton(onClick = { showConsoleSheet = true }, modifier = Modifier.size(40.dp)) {
                        Icon(HugeIcons.Bug01, contentDescription = stringResource(R.string.webview_console_logs), modifier = Modifier.size(18.dp))
                    }
                }
            }
            }
        }
        }
    }

    if (showConsoleSheet) {
        ModalBottomSheet(
            onDismissRequest = { showConsoleSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.webview_console_logs),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                SelectionContainer {
                    LazyColumn {
                        items(state.consoleMessages) { message ->
                            Text(
                                text = "${message.messageLevel().name}: ${message.message()}\n" +
                                    "Source: ${message.sourceId()}:${message.lineNumber()}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetbrainsMono,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                color = when (message.messageLevel().name) {
                                    "ERROR" -> MaterialTheme.colorScheme.error
                                    "WARNING" -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                if (state.consoleMessages.isEmpty()) {
                    Text(
                        text = "No console messages",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewControlsSurface(inheritBackground: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val appearance = LocalSettings.current.advancedAppearanceSetting
    val baseScheme = LocalBackgroundBaseColorScheme.current ?: MaterialTheme.colorScheme
    if (inheritBackground) {
        // Reuse the existing surface tint/readability policy; no duplicate wallpaper.
        IsolatedAppearanceSurface(
            style = appearance.pageSurfaceStyle,
            surfaceOpacity = appearance.pageSurfaceOpacity,
            blurRadius = appearance.globalBackgroundBlurRadius,
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
        ) { content() }
    } else {
        Box(modifier.background(baseScheme.surface.copy(alpha = .94f), MaterialTheme.shapes.large)) { content() }
    }
}
