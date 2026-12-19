package me.rerere.rikkahub.ui.theme

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.TextColorMode
import me.rerere.rikkahub.data.datastore.usesQuoteGradient
import me.rerere.rikkahub.ui.components.ui.AppearanceBackgroundSpec
import me.rerere.rikkahub.ui.components.ui.GlassBackdrop
import me.rerere.material3.hctColorFromArgb

internal val LocalSpatialQuotePalette = compositionLocalOf<SpatialQuotePalette?> { null }
/** Optional observer scoped to a synthetic Debug fixture; no global logging or user text capture. */
internal val LocalQuoteMaskObserver = staticCompositionLocalOf<((QuoteMaskBrush, Boolean) -> Unit)?> { null }
internal val LocalQuotePipelineObserver = staticCompositionLocalOf<((String) -> Unit)?> { null }
internal val LocalQuoteSurfaceTint = compositionLocalOf { Color.Transparent }

internal fun spatialQuotesEnabled(mode: TextColorMode, source: String?, opacity: Float, gradient: Boolean,
    highlightEnabled: Boolean = true): Boolean =
    highlightEnabled && mode == TextColorMode.APP_BACKGROUND && !source.isNullOrBlank() && opacity.isFinite() && opacity > 0f && !gradient

internal class QuoteColorField(val source: Bitmap, val lut: MaterialQuoteLut, val tint: Color,
    val base: Color, val fallbackHue: Double, val bitmap: Bitmap?, val preferLight: Boolean) {
    val dataUrl: String by lazy {
        val bytes = java.io.ByteArrayOutputStream().use { output ->
            requireNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, output); output.toByteArray()
        }
        "data:image/png;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }
}

internal class SpatialQuotePalette(private val image: ImageBitmap, private val lut: MaterialQuoteLut,
    private val base: Color, seed: Color, val geometry: GlassBackdrop, private val preferLight: Boolean = true) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fields = LinkedHashMap<Color, Deferred<QuoteColorField>>()
    private val gradients = LinkedHashMap<QuoteGradientKey, Deferred<QuoteGradientField>>()
    private val mutex = Mutex()
    private val fallbackHue = hctColorFromArgb(seed.toArgb()).hue
    private val software: Bitmap by lazy {
                val source = image.asAndroidBitmap()
                val size = quoteFallbackSize(source.width, source.height)
                val resized = Bitmap.createScaledBitmap(source, size.first, size.second, true)
                val readable = if (resized.config == Bitmap.Config.HARDWARE) requireNotNull(resized.copy(Bitmap.Config.ARGB_8888, false)) else resized
                if (resized !== readable && resized !== source) resized.recycle()
                readable
    }
    fun close() { scope.cancel() }
    private val glyphStatistics by lazy { scope.async {
        val bitmap = software
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        QuoteGlyphSampler(bitmap.width, bitmap.height, pixels, base)
    } }
    suspend fun glyphSampler(): QuoteGlyphSampler = glyphStatistics.await()
    suspend fun gradient(tint: Color, emPx: Float, preview: Boolean = false): QuoteGradientField {
        val sampler = glyphSampler()
        val key = QuoteGradientKey(tint, quoteGradientRadius(emPx, geometry.size.width, sampler.width), preview)
        while (true) {
            var pending: Deferred<QuoteGradientField>? = null
            val task = mutex.withLock {
                gradients[key]?.let { return@withLock it }
                if (gradients.size >= 4) {
                    val completed=gradients.entries.firstOrNull { it.value.isCompleted }?.key
                    if (completed != null) gradients.remove(completed)
                    else {
                        // Keep the exact tint and glyph radius. Borrowing the
                        // nearest pending field changes the sampled neighborhood.
                        // Wait outside the lock without cancelling visible text.
                        pending = gradients.values.first()
                        return@withLock null
                    }
                }
                gradients[key] ?: scope.async {
                    // Retain full bounded resolution for narrow coherent features.
                    val factor = if (preview) minOf(1.0, 128.0 / maxOf(sampler.width, sampler.height)) else 1.0
                    val size = (sampler.width * factor).toInt().coerceAtLeast(1) to
                        (sampler.height * factor).toInt().coerceAtLeast(1)
                    val width = size.first
                    val height = size.second
                    val pixels = IntArray(width*height)
                    val overlay = QuoteRgb.fromColor(tint)
                    for (y in 0 until height) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        for (x in 0 until width) {
                            val sample = quoteGradientSample(sampler,(x+.5f)*sampler.width/width,
                                (y+.5f)*sampler.height/height,key.radius.toFloat())
                            val painted = sample.mean.mix(overlay,tint.alpha.toDouble())
                            val luminance = painted.luminance()
                            // Keep one foreground polarity for the whole captured
                            // background. The 3.1.1 path did this through the
                            // configured readability color; deciding polarity for
                            // every pixel makes a glyph flip between black and
                            // white when a small bright feature crosses it, which
                            // appears as broken strokes. Local luminance still
                            // controls the tone and hue continuously.
                            pixels[y*width+x] = continuousQuoteRgb(sample.mean,
                                luminance, fallbackHue, lut, preferLight,
                                sample.deviation * .25 * (1-tint.alpha)).toColor().toArgb()
                        }
                    }
                    QuoteGradientField(Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888))
                }.also {
                    gradients[key] = it
                    // Owner tasks survive lazy paragraph disposal. Bound the shared
                    // cache, including queued work, instead of caching per message.
                }
            }
            if (task != null) return task.await()
            pending!!.join()
        }
    }
    suspend fun field(tint: Color, needsTexture: Boolean = true): QuoteColorField {
        if (!needsTexture) return QuoteColorField(image.asAndroidBitmap(), lut, tint, base, fallbackHue, null, preferLight)
        // Work belongs to the background, not the first lazy paragraph asking
        // for it. A paragraph scrolled away cannot repeatedly cancel/restart it.
        val task = mutex.withLock {
            fields[tint] ?: scope.async { buildField(tint) }.also { task ->
                fields[tint] = task
                if (fields.size > 2) fields.entries.firstOrNull { it.key != tint && it.value.isCompleted }?.key?.let { fields.remove(it) }
            }
        }
        return task.await()
    }
    private suspend fun buildField(tint: Color): QuoteColorField {
            val source = image.asAndroidBitmap()
            val sampled = software
            val pixels = IntArray(sampled.width * sampled.height)
            sampled.getPixels(pixels, 0, sampled.width, 0, 0, sampled.width, sampled.height)
            val hues = HashMap<Int, Double>()
            for (i in pixels.indices) {
                if (i % sampled.width == 0) kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val painted = Color(pixels[i]).compositeOver(base)
                val hue = hues.getOrPut(painted.toArgb()) {
                    hctColorFromArgb(painted.toArgb()).let { quoteSourceHue(it.hue, it.chroma, fallbackHue) }
                }
                if (hues.size > 65536) hues.clear()
                pixels[i] = lut.color(hue, wcagRelativeLuminance(tint.compositeOver(painted)).toDouble(), preferLight)
            }
            return QuoteColorField(source, lut, tint, base, fallbackHue,
                Bitmap.createBitmap(pixels, sampled.width, sampled.height, Bitmap.Config.ARGB_8888), preferLight)
    }
}

internal fun quoteFallbackSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val scale = minOf(1.0, 1024.0 / maxOf(width, height))
    return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
}

/** Capture only the existing background layer after its image/transition is
 * ready. Crop, EXIF, blur, alpha, overlays and color space are already rendered.
 * This is not a window screenshot and never includes messages or menus. */
@Composable
internal fun rememberSpatialQuotePalette(spec: AppearanceBackgroundSpec, geometry: GlassBackdrop): SpatialQuotePalette? {
    val mode = LocalTextColorMode.current
    val enabled = spatialQuotesEnabled(mode, spec.background, spec.opacity, spec.useGradientBackground,
        me.rerere.rikkahub.ui.context.LocalSettings.current.displaySetting.usesQuoteGradient())
    val base = (LocalBaseThemeColorScheme.current ?: androidx.compose.material3.MaterialTheme.colorScheme).background
    val dimensions = geometry.size
    val layer = geometry.layer
    val ready = geometry.imageSource == spec.background && geometry.imageGeneration > 0
    val seed = spec.readability?.seedArgb?.let(::Color) ?: androidx.compose.material3.MaterialTheme.colorScheme.primary
    val preferLight = spec.readability?.foreground?.let { wcagRelativeLuminance(it) >= .179f } ?: true
    val key = listOf(enabled, spec.background, spec.opacity, spec.blurRadius, base, dimensions, layer, ready, geometry.imageGeneration)
    val state = remember(key) { mutableStateOf<Pair<ImageBitmap, MaterialQuoteLut>?>(null) }
    val assets = androidx.compose.ui.platform.LocalContext.current.assets
    val observer = LocalQuotePipelineObserver.current
    LaunchedEffect(key) {
        observer?.invoke("background:enabled=$enabled:ready=$ready:size=$dimensions")
        if (!enabled || !ready || layer == null || dimensions.width <= 0 || dimensions.height <= 0 ||
            dimensions.width.toLong() * dimensions.height > 8_000_000L) return@LaunchedEffect
        try {
            // AnimatedContent finishes its wallpaper crossfade in 320ms.
            // No capture/decoding takes place during ordinary chat scrolling.
            delay(360)
            withFrameNanos { }; withFrameNanos { }
            observer?.invoke("capture-and-lut-start")
            val capturedLayer = layer.toImageBitmap()
            observer?.invoke("background-captured")
            val lut = MaterialQuoteLut.get(assets) { status -> observer?.invoke(status) }
            state.value = capturedLayer to lut
            observer?.invoke("capture-and-lut-ready")
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: RuntimeException) { /* Keep the established static quote color. */ }
        catch (_: OutOfMemoryError) { /* Do not retry an oversized texture. */ }
    }
    val captured = state.value
    val palette = remember(captured, seed, geometry, base, preferLight) {
        captured?.let { SpatialQuotePalette(it.first, it.second, base, seed, geometry, preferLight) }
    }
    DisposableEffect(palette) { onDispose { palette?.close() } }
    return palette
}

/** Offset updates invalidate drawing only. They never rebuild AnnotatedString,
 * reparse Markdown or remeasure the paragraph while the list scrolls. */
internal data class PositionedQuoteStyle(val brush: QuoteMaskBrush?, val modifier: Modifier) {
    fun onTextLayout(layout: androidx.compose.ui.text.TextLayoutResult) { brush?.onLayout(layout) }
}

@Composable
internal fun rememberQuoteColorField(enabled: Boolean, needsTexture: Boolean = true): Pair<SpatialQuotePalette, QuoteColorField>? {
    val gradientEnabled = me.rerere.rikkahub.ui.context.LocalSettings.current.displaySetting.usesQuoteGradient()
    val palette = LocalSpatialQuotePalette.current.takeIf { enabled && gradientEnabled }
    val tint = LocalQuoteSurfaceTint.current
    val fieldState = remember(palette, tint, needsTexture) { mutableStateOf<QuoteColorField?>(null) }
    LaunchedEffect(palette, tint, needsTexture) {
        try { fieldState.value = palette?.field(tint, needsTexture) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: RuntimeException) { fieldState.value = null }
        catch (_: OutOfMemoryError) { fieldState.value = null }
    }
    val field = fieldState.value
    return if (palette == null || field == null) null else palette to field
}

@Composable
internal fun rememberPositionedQuoteStyle(enabled: Boolean, emPx: Float = 48f): PositionedQuoteStyle {
    val (palette, field) = rememberQuoteColorField(enabled, false) ?: return PositionedQuoteStyle(null, Modifier)
    val pipelineObserver = LocalQuotePipelineObserver.current
    val gradient by produceState<QuoteGradientField?>(null, palette, field.tint, emPx) {
        try {
            pipelineObserver?.invoke("gradient-start")
            value = palette.gradient(field.tint,emPx,preview = true)
            pipelineObserver?.invoke("gradient-preview-ready")
            value = palette.gradient(field.tint,emPx)
            pipelineObserver?.invoke("gradient-ready")
        }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: RuntimeException) { /* Retain an already displayed preview. */ }
        catch (_: OutOfMemoryError) { /* Retain an already displayed preview. */ }
    }
    val texture = gradient ?: return PositionedQuoteStyle(null, Modifier)
    val view = androidx.compose.ui.platform.LocalView.current
    val brush = remember(field, palette, view) {
        QuoteMaskBrush(field.lut.color(field.fallbackHue,.1,field.preferLight),texture,palette.geometry,view)
    }
    val transition = remember(brush) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(brush, texture) {
        if (brush.updateField(texture)) {
            transition.snapTo(0f)
            transition.animateTo(1f, androidx.compose.animation.core.tween(240))
            brush.finishTransition()
        }
    }
    val observer = LocalQuoteMaskObserver.current
    DisposableEffect(brush, observer) {
        observer?.invoke(brush, true)
        onDispose { observer?.invoke(brush, false) }
    }
    val target = remember(brush) { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val movement = remember(brush) { mutableStateOf<Pair<Offset,Offset>?>(null) }
    return PositionedQuoteStyle(brush, Modifier.onGloballyPositioned { coordinates ->
        target.value = coordinates
        // LayoutCoordinates is a stable object even when a scrolling parent
        // moves it. Observe numeric positions to invalidate the cached drawing.
        movement.value = coordinates.positionOnScreen() to coordinates.localToScreen(
            Offset(coordinates.size.width.toFloat(),coordinates.size.height.toFloat()))
    }.drawWithContent {
        val coordinates = target.value?.takeIf { it.isAttached && movement.value != null }
        if (coordinates != null) {
            val origin = coordinates.positionOnScreen()
            val scale = me.rerere.rikkahub.ui.components.ui.glassScreenScale(origin,
                coordinates.localToScreen(Offset(coordinates.size.width.toFloat(), 0f)),
                coordinates.localToScreen(Offset(0f, coordinates.size.height.toFloat())), coordinates.size)
            brush.draw(this,origin,scale,transition.value) { drawContent() }
        } else {
            brush.fallback()
            drawContent()
        }
    })
}
