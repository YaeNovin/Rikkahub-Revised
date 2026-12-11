package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.BackgroundSurfaceStyle
import me.rerere.rikkahub.ui.theme.*
import kotlin.math.roundToInt

/** Real content behind an overlay. Wallpaper-only sources belong to page cards;
 * replaying them here would erase images, controls, and previously opened menus. */
@Composable
internal fun OverlayMaterialSurface(
    style: BackgroundSurfaceStyle, opacity: Float, blurRadius: Float, effectsEnabled: Boolean,
    modifier: Modifier, shape: Shape, content: @Composable BoxScope.() -> Unit,
) {
    val caps = LocalAdvancedAppearanceCapabilities.current
    val saving = LocalGlassPowerSave.current
    val inlineScene = LocalInlineOverlayScene.current
    val wallpaperScene = LocalGlassBackdrop.current
    val alpha = finiteAppearanceValue(opacity, 0f, 1f, 1f)
    // Sampling remains available with optical effects disabled: translucency is
    // still the chosen material, and a single capture needs no animation loop.
    val snapshot = rememberAcrylicSceneSnapshot(alpha < 1f && inlineScene == null)
    val currentWindow = rememberOverlaySceneSource(snapshot)
    val plan = resolveMaterialSurface(style, alpha, blurRadius, effectsEnabled,
        caps.supportsRealtimeBlur, snapshot != null || inlineScene?.layer != null,
        if (LocalGlassBusy.current) minOf(8f, caps.maxLiveBlurRadius) else caps.maxLiveBlurRadius, saving)
    val base = LocalBackgroundBaseColorScheme.current ?: LocalBaseThemeColorScheme.current ?: MaterialTheme.colorScheme
    val mica = rememberMicaPalette()
    val scheme = if (style == BackgroundSurfaceStyle.MICA) micaColorScheme(base, mica) else base
    val tint = when (style) {
        BackgroundSurfaceStyle.MICA -> mica.card
        BackgroundSurfaceStyle.ACRYLIC -> lerp(scheme.surfaceContainerLow, scheme.primary, .065f)
        else -> scheme.background
    }.copy(alpha = plan.opacity)
    val fallback = scheme.surfaceContainerLow.copy(alpha = 1f)
    val samples = snapshot?.samples ?: LocalAppearanceBackground.current?.readability?.backgrounds?.takeIf { inlineScene != null } ?: listOf(fallback)
    val backgrounds = samples.map { tint.compositeOver(it.compositeOver(fallback)) }
    val seed = currentTextPaletteSeed()
    val foreground = remember(backgrounds, seed, scheme.onSurface) {
        textForegroundFor(backgrounds, seed, scheme.onSurface)
    }
    val themeText = LocalTextColorMode.current == me.rerere.rikkahub.data.datastore.TextColorMode.THEME
    val ink = if (themeText) scheme.onSurface else foreground
    var origin by remember { mutableStateOf(Offset.Zero) }
    var screenScale by remember { mutableStateOf(Offset(1f, 1f)) }
    Box(modifier.clip(shape).onGloballyPositioned {
        origin = it.positionOnScreen()
        screenScale = glassScreenScale(origin, it.localToScreen(Offset(it.size.width.toFloat(), 0f)),
            it.localToScreen(Offset(0f, it.size.height.toFloat())), it.size)
    }) {
        Canvas(Modifier.matchParentSize().then(if (plan.blurRadius > 0f)
            Modifier.blur(plan.blurRadius.dp, BlurredEdgeTreatment.Rectangle) else Modifier)) {
            drawRect(fallback)
            if (inlineScene?.layer != null) {
                // The page source intentionally excludes its sibling wallpaper.
                // Compose both layers in their real order before applying material.
                wallpaperScene?.let { drawOverlayLayer(it, origin, screenScale) }
                drawOverlayLayer(inlineScene, origin, screenScale)
            } else snapshot?.let { drawOverlaySnapshot(it, origin, screenScale) }
        }
        Box(Modifier.matchParentSize().background(tint).then(if (plan.grainEnabled) Modifier.drawWithCache {
            val brush = ShaderBrush(ImageShader(acrylicGrain, TileMode.Repeated, TileMode.Repeated))
            onDrawBehind { drawRect(brush, alpha = .018f * plan.opacity) }
        } else Modifier).border(1.dp, scheme.outlineVariant.copy(alpha = .32f * alpha), shape))
        if (style == BackgroundSurfaceStyle.LIQUID_GLASS && effectsEnabled && !saving) {
            LiquidGlassSurfaceLayers(Modifier.matchParentSize(), strength = .92f, shape = shape)
        }
        MaterialTheme(colorScheme = scheme.copy(onSurface = ink, onSurfaceVariant = ink, onBackground = ink)) {
            CompositionLocalProvider(
                LocalContentColor provides ink, LocalOverlaySceneSource provides currentWindow,
                LocalInlineOverlayScene provides null, LocalInsideGlassSurface provides true,
                LocalGlassBackdrop provides null, LocalGlobalBackgroundHazeState provides null,
                LocalAppearanceBackground provides null,
                LocalSpatialQuotePalette provides null,
                me.rerere.rikkahub.ui.components.richtext.LocalTextSurfaceBackgrounds provides backgrounds,
                LocalChatBackgroundForeground provides ink,
            ) { content() }
        }
    }
}

private fun DrawScope.drawOverlayLayer(source: GlassBackdrop, origin: Offset, screenScale: Offset) {
    val transform = glassSamplingTransform(source.origin, source.screenScale, origin, screenScale)
    translate(transform.translation.x, transform.translation.y) {
        scale(transform.scale.x, transform.scale.y, pivot = Offset.Zero) { source.layer?.let { drawLayer(it) } }
    }
}

private fun DrawScope.drawOverlaySnapshot(snapshot: AcrylicSceneSnapshot, origin: Offset, screenScale: Offset) {
    snapshot.underlay?.let { drawOverlaySnapshot(it, origin, screenScale) }
    drawImage(snapshot.image,
        dstOffset = IntOffset(((snapshot.origin.x - origin.x) / screenScale.x).roundToInt(),
            ((snapshot.origin.y - origin.y) / screenScale.y).roundToInt()),
        dstSize = IntSize((snapshot.size.width / screenScale.x).roundToInt().coerceAtLeast(1),
            (snapshot.size.height / screenScale.y).roundToInt().coerceAtLeast(1)))
}
