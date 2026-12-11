package me.rerere.rikkahub

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.ui.components.ui.GlassBackdrop
import me.rerere.rikkahub.ui.theme.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.floor

/** Real GPU pixels against independent CPU MCU reference, including tiny stripes,
 * transparent pixels, neutral patches, hue wrap and an opaque bubble tint. */
class QuoteShaderRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Probe() } }
    }

    @Composable
    private fun Probe() {
        val colors = remember { intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(),
            0xFF00FFFF.toInt(), 0xFFFFFF00.toInt(), 0xFFFF00FF.toInt(), 0xFF808080.toInt(),
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0x8044AAFF.toInt(), 0x00FF0000, 0xFFCF5388.toInt()) }
        val source = remember { Bitmap.createBitmap(129, 65, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) for (x in 0 until width) setPixel(x, y, colors[(x / 10).coerceAtMost(colors.lastIndex)])
            // A 2-pixel feature deliberately falls between the old 12 sample columns.
            for (y in 0 until height) for (x in 42..43) setPixel(x, y, 0xFFFF8800.toInt())
        } }
        val base = Color(0xFF182030)
        val tint = Color.White.copy(alpha = .23f)
        var field by remember { mutableStateOf<QuoteColorField?>(null) }
        var nativeBounds by remember { mutableStateOf(Rect.Zero) }
        var fallbackBounds by remember { mutableStateOf(Rect.Zero) }
        var report by remember { mutableStateOf("Preparing GPU check") }
        LaunchedEffect(Unit) {
            val palette = SpatialQuotePalette(source.asImageBitmap(), MaterialQuoteLut.get(), base, Color.Blue, GlassBackdrop())
            try { field = palette.field(tint) } finally { palette.close() }
        }
        val shader = remember(field) { field?.let { createQuoteShader(it, true) } }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(report)
            if (shader != null) Canvas(Modifier.fillMaxWidth().height(170.dp).onGloballyPositioned { nativeBounds = it.boundsInWindow() }) {
                val matrix = android.graphics.Matrix().apply { setScale(size.width / source.width, size.height / source.height) }
                shader.setLocalMatrix(matrix)
                drawRect(ShaderBrush(shader))
            }
            field?.let { value -> androidx.compose.foundation.Image(requireNotNull(value.bitmap).asImageBitmap(), null,
                Modifier.fillMaxWidth().height(170.dp).onGloballyPositioned { fallbackBounds = it.boundsInWindow() },
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
        }
        LaunchedEffect(field, nativeBounds, fallbackBounds) {
            val value = field ?: return@LaunchedEffect
            if (nativeBounds == Rect.Zero || fallbackBounds == Rect.Zero) return@LaunchedEffect
            delay(400)
            val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, bitmap, { status ->
                if (status != PixelCopy.SUCCESS) return@request
                val checks = JSONArray()
                var maximum = 0
                for (x in listOf(5,15,25,35,42,43,45,55,65,75,85,95,105,115,125)) {
                    for ((backend, bounds) in listOf("AGSL" to nativeBounds, "texture" to fallbackBounds)) {
                        val px = (bounds.left + (x + .5f) * bounds.width / source.width).roundToInt().coerceIn(0, bitmap.width - 1)
                        val py = (bounds.top + bounds.height / 2).roundToInt().coerceIn(0, bitmap.height - 1)
                        // A physical pixel centre need not land on a source texel
                        // centre. The GPU filters the input before color math;
                        // Image filters the finished texture afterwards. Compare
                        // each with its actual bilinear sampling contract.
                        val sourceX = (px + .5f - bounds.left) * source.width / bounds.width - .5f
                        val left = floor(sourceX).toInt().coerceIn(0, source.width - 1)
                        val right = (left + 1).coerceAtMost(source.width - 1)
                        val fraction = (sourceX - floor(sourceX)).coerceIn(0f, 1f)
                        fun blend(a: Color, b: Color): Color {
                            val alpha = a.alpha * (1 - fraction) + b.alpha * fraction
                            if (alpha <= 0f) return Color.Transparent
                            return Color((a.red * a.alpha * (1 - fraction) + b.red * b.alpha * fraction) / alpha,
                                (a.green * a.alpha * (1 - fraction) + b.green * b.alpha * fraction) / alpha,
                                (a.blue * a.alpha * (1 - fraction) + b.blue * b.alpha * fraction) / alpha, alpha)
                        }
                        fun quote(color: Color) = materialQuoteColor(color, tint, base, value.fallbackHue, value.lut, value.preferLight)
                        val a = Color(source.getPixel(left,32)); val b = Color(source.getPixel(right,32))
                        val expected = (if (backend == "AGSL") quote(blend(a,b)) else blend(quote(a),quote(b))).toArgb()
                        val actual = bitmap.getPixel(px, py)
                        val error = listOf(16,8,0).maxOf { shift -> abs((expected ushr shift and 255) - (actual ushr shift and 255)) }
                        maximum = maxOf(maximum, error)
                        checks.put(JSONObject().put("backend",backend).put("x",x).put("expected",expected).put("actual",actual).put("maxRgbError",error))
                    }
                }
                val result = JSONObject().put("passed",maximum <= 10).put("maxRgbError",maximum).put("checks",checks)
                File(filesDir,"quote-shader-results.json").writeText(result.toString(2))
                bitmap.recycle()
                report = "GPU / texture check: max RGB error $maximum"
            }, Handler(Looper.getMainLooper()))
        }
    }
}
