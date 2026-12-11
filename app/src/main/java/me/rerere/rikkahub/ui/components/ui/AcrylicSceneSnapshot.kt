package me.rerere.rikkahub.ui.components.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import android.view.WindowManager
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.suspendCancellableCoroutine
import me.rerere.rikkahub.utils.getActivity
import kotlin.coroutines.resume
import kotlin.math.roundToInt

internal data class AcrylicSceneSnapshot(val image: ImageBitmap, val origin: Offset, val size: IntSize,
    val samples: List<Color>, val underlay: AcrylicSceneSnapshot? = null)

/** A source is captured before entering a new window. In particular, a menu opened
 * in a preview/dialog must sample that window, rather than always the activity. */
internal data class OverlaySceneSource(val view: View, val window: Window?, val underlay: AcrylicSceneSnapshot? = null)
internal val LocalOverlaySceneSource = compositionLocalOf<OverlaySceneSource?> { null }
internal val LocalInlineOverlayScene = compositionLocalOf<GlassBackdrop?> { null }

@Composable
internal fun rememberOverlaySceneSource(underlay: AcrylicSceneSnapshot? = null): OverlaySceneSource {
    val view = LocalView.current
    val activityWindow = LocalContext.current.getActivity()?.window
    val inherited = LocalOverlaySceneSource.current
    return remember(view, activityWindow, inherited, underlay) {
        var parent = view.parent
        var window: Window? = null
        while (parent != null && window == null) {
            window = (parent as? DialogWindowProvider)?.window
            parent = parent.parent
        }
        if (window == null && view.rootView === activityWindow?.decorView) window = activityWindow
        if (underlay == null && inherited?.view === view.rootView) inherited
        else OverlaySceneSource(view.rootView, window, underlay)
    }
}

/** Fullscreen previews own a window even if they do not use a material surface. */
@Composable
internal fun OverlaySceneScope(content: @Composable () -> Unit) {
    val appearance = me.rerere.rikkahub.ui.context.LocalSettings.current.advancedAppearanceSetting
    // A fullscreen image may leave transparent margins. Keep the real parent
    // beneath those pixels rather than filling them with a guessed theme color.
    val underlay = rememberAcrylicSceneSnapshot(appearance.overlaySurfaceStyle !=
        me.rerere.rikkahub.data.datastore.BackgroundSurfaceStyle.OPAQUE && appearance.overlaySurfaceOpacity < 1f)
    val source = rememberOverlaySceneSource(underlay)
    androidx.compose.runtime.CompositionLocalProvider(LocalOverlaySceneSource provides source,
        LocalInlineOverlayScene provides null, LocalGlassBackdrop provides null,
        me.rerere.rikkahub.ui.theme.LocalSpatialQuotePalette provides null, content = content)
}

internal fun acrylicSnapshotSize(width: Int, height: Int): IntSize {
    if (width <= 0 || height <= 0) return IntSize.Zero
    val scale = minOf(1f, 1280f / maxOf(width, height))
    return IntSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

/** One bounded bitmap of the immediate parent window per open overlay. Never read
 * the screen compositor or the overlay's own window, and never write pixels to disk. */
private suspend fun captureAcrylicScene(source: OverlaySceneSource): AcrylicSceneSnapshot? {
    val view = source.view
    fun secure() = (source.window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE != 0 ||
        ((view.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE != 0
    if (!view.isAttachedToWindow || !view.isHardwareAccelerated ||
        secure()) return null
    val size = IntSize(view.width, view.height)
    val target = acrylicSnapshotSize(size.width, size.height)
    if (target == IntSize.Zero) return null
    val position = IntArray(2).also(view::getLocationOnScreen)
    val bitmap = Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        try {
            val complete: (Int) -> Unit = { result ->
                if (result == PixelCopy.SUCCESS && continuation.isActive &&
                    !secure() && view.isAttachedToWindow &&
                    view.width == size.width && view.height == size.height) {
                    val samples = List(64) { index ->
                        Color(bitmap.getPixel(((index % 8 + .5f) * bitmap.width / 8).toInt().coerceAtMost(bitmap.width - 1),
                            ((index / 8 + .5f) * bitmap.height / 8).toInt().coerceAtMost(bitmap.height - 1)))
                    }
                    continuation.resume(AcrylicSceneSnapshot(bitmap.asImageBitmap(),
                        Offset(position[0].toFloat(), position[1].toFloat()), size, samples, source.underlay))
                } else {
                    bitmap.recycle()
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            val handler = Handler(Looper.getMainLooper())
            if (Build.VERSION.SDK_INT >= 34) {
                // Also supports Compose PopupWindow, which exposes no Window object.
                PixelCopy.request(PixelCopy.Request.Builder.ofWindow(view)
                    .setSourceRect(android.graphics.Rect(0, 0, size.width, size.height))
                    .setDestinationBitmap(bitmap).build(), { handler.post(it) }) { complete(it.status) }
            } else if (source.window != null) {
                PixelCopy.request(source.window, bitmap, { complete(it) }, handler)
            } else {
                // Older popup windows contain native Compose menu content. Their
                // view tree is the public fallback; it never samples a different window.
                val canvas = Canvas(bitmap)
                canvas.scale(target.width.toFloat() / size.width, target.height.toFloat() / size.height)
                view.draw(canvas)
                complete(PixelCopy.SUCCESS)
            }
        } catch (_: RuntimeException) {
            bitmap.recycle()
            if (continuation.isActive) continuation.resume(null)
        }
    }
}

@Composable
internal fun rememberAcrylicSceneSnapshot(enabled: Boolean, source: OverlaySceneSource? = null): AcrylicSceneSnapshot? {
    val activityWindow = LocalContext.current.getActivity()?.window
    val parent = source ?: LocalOverlaySceneSource.current ?: activityWindow?.let { OverlaySceneSource(it.decorView, it) }
    val ownRoot = LocalView.current.rootView
    val safeSource = parent?.takeUnless { it.view === ownRoot }
    val configuration = LocalConfiguration.current
    // Layout/orientation changes discard the old coordinate space immediately.
    var snapshot by remember(safeSource, configuration.screenWidthDp, configuration.screenHeightDp, enabled) {
        mutableStateOf<AcrylicSceneSnapshot?>(null)
    }
    LaunchedEffect(safeSource, configuration.screenWidthDp, configuration.screenHeightDp, enabled) {
        if (!enabled || safeSource == null) return@LaunchedEffect
        withFrameNanos { }
        snapshot = captureAcrylicScene(safeSource)
        if (snapshot == null) {
            withFrameNanos { }
            snapshot = captureAcrylicScene(safeSource)
        }
    }
    return snapshot
}
