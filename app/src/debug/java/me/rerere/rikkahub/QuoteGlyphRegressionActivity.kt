package me.rerere.rikkahub

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import me.rerere.rikkahub.ui.components.ui.GlassBackdrop
import me.rerere.rikkahub.ui.theme.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** PixelCopy compares solid glyph interiors with the computed glyph colors. The
 * identity-mask pass has identical typography and positions, including combining
 * marks. Synthetic source alternates one-pixel stripes to expose stroke splits. */
class QuoteGlyphRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Probe() } }
    }

    private suspend fun capture(): Bitmap = suspendCancellableCoroutine { continuation ->
        val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bitmap, { status ->
            if (continuation.isActive) {
                if (status == PixelCopy.SUCCESS) continuation.resumeWith(Result.success(bitmap))
                else continuation.resumeWith(Result.failure(IllegalStateException("PixelCopy $status")))
            } else bitmap.recycle()
        }, Handler(Looper.getMainLooper()))
    }

    @Composable private fun Probe() {
        var brush by remember { mutableStateOf<GlyphQuoteBrush?>(null) }
        var mask by remember { mutableStateOf(false) }
        var calibration by remember { mutableStateOf(false) }
        var shift by remember { mutableFloatStateOf(0f) }
        var origin by remember { mutableStateOf(Offset.Zero) }
        var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var textLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
        val density = LocalDensity.current.density
        var status by remember { mutableStateOf("Preparing glyph checks") }
        val geometry = remember { GlassBackdrop().apply { size = IntSize(1024, 2048) } }
        val text = "ABCDEFGHIJKLMN\n区域色彩测试中文\né a\u0308 ffi العربية\n𠮷 👩‍🔬"
        LaunchedEffect(Unit) {
            var pixels = IntArray(512 * 512) { i ->
                if ((i % 512) % 2 == 0) 0xFF102464.toInt() else if (i / 512 < 256) 0xFFF8AE65.toInt() else 0xFF60D8D0.toInt()
            }
            val real = intent.getBooleanExtra("real", false)
            val bitmap = if (real) {
                geometry.size = IntSize(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
                val input = android.graphics.BitmapFactory.decodeFile(File(filesDir,"quote-reference.jpeg").absolutePath)
                val target = Bitmap.createBitmap(512, (512f * geometry.size.height / geometry.size.width).toInt(), Bitmap.Config.ARGB_8888)
                val scale = maxOf(target.width.toFloat()/input.width,target.height.toFloat()/input.height)
                val matrix = android.graphics.Matrix().apply { setScale(scale,scale)
                    postTranslate((target.width-input.width*scale)/2,(target.height-input.height*scale)/2) }
                android.graphics.Canvas(target).drawBitmap(input,matrix,android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                input.recycle()
                pixels = IntArray(target.width*target.height); target.getPixels(pixels,0,target.width,0,0,target.width,target.height)
                target
            } else Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
            val field = QuoteColorField(bitmap, MaterialQuoteLut.get(), Color.Transparent, Color.Black, 280.0, null, true)
            if (real) {
                File(filesDir,"quote-experiment-source.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                val points = IntArray(pixels.size) { materialQuoteColor(Color(pixels[it]),Color.Transparent,Color.Black,280.0,field.lut,true).toArgb() }
                val pointMap = Bitmap.createBitmap(points,bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888)
                File(filesDir,"quote-experiment-points.png").outputStream().use { pointMap.compress(Bitmap.CompressFormat.PNG,100,it) }; pointMap.recycle()
            }
            brush = GlyphQuoteBrush(field, QuoteGlyphSampler(bitmap.width, bitmap.height, pixels, Color.Black), geometry,
                !intent.getBooleanExtra("compat", false))
        }
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(18.dp)) {
            Text(status, color = Color.White, fontSize = 14.sp)
            Spacer(Modifier.height(24.dp))
            brush?.let { b ->
                val styled = remember(text,b) { AnnotatedString.Builder(text).apply {
                    b.ranges(text,0,text.length).forEach { range -> addStyle(SpanStyle(brush=range.brush),range.start,range.end) }
                }.toAnnotatedString() }
                Text(styled, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp,
                    modifier = Modifier.graphicsLayer { translationY = shift * density }
                        .onGloballyPositioned { coordinates = it }
                        .drawWithContent {
                            coordinates?.takeIf { it.isAttached }?.let { origin = it.positionOnScreen() }
                            b.position(origin, Offset(1f,1f))
                            // Keep identical paint runs/font hinting in both
                            // passes. Replacing BrushSpans with one ColorSpan
                            // changes Android's run boundaries and AA raster.
                            b.paintColors(if (mask) List(b.glyphs.size) { i ->
                                val id=i+1
                                Color(0xFF0000FF.toInt() or ((id%8*32) shl 16) or ((id/8*32) shl 8))
                            } else b.lastColors)
                            if (calibration) drawRect(b) else drawContent()
                        },
                    onTextLayout = { if (!mask) { textLayout = it; b.onLayout(it) } })
            }
        }
        LaunchedEffect(brush) {
            val b = brush ?: return@LaunchedEffect
            val cases = JSONArray()
            for (position in listOf(0f, .25f, 17.5f)) {
                shift = position; mask = false; delay(300); withFrameNanos { }
                val colored = capture()
                val colors = b.lastColors.toList(); val glyphs = b.glyphs.toList()
                val actualOrigin = origin
                if (position == 0f && intent.getBooleanExtra("real",false)) {
                    calibration = true; delay(180)
                    val calibrated = capture()
                    File(filesDir,"quote-experiment-shader.png").outputStream().use { calibrated.compress(Bitmap.CompressFormat.PNG,100,it) }
                    calibrated.recycle(); calibration = false; delay(100)
                }
                mask = true; delay(180); withFrameNanos { }
                val white = capture()
                if (position == 0f && intent.getBooleanExtra("real",false)) {
                    File(filesDir,"quote-experiment-color.png").outputStream().use { colored.compress(Bitmap.CompressFormat.PNG,100,it) }
                    File(filesDir,"quote-experiment-mask.png").outputStream().use { white.compress(Bitmap.CompressFormat.PNG,100,it) }
                    val layoutJson = JSONArray(glyphs.mapIndexed { i, g -> JSONObject().put("text",text.substring(g.start,g.end))
                        .put("bounds",JSONArray(listOf(actualOrigin.x+g.bounds.left,actualOrigin.y+g.bounds.top,
                            actualOrigin.x+g.bounds.right,actualOrigin.y+g.bounds.bottom)))
                        .put("color", colors[i].toArgb()) })
                    File(filesDir,"quote-experiment-layout.json").writeText(layoutJson.toString(2))
                    textLayout?.let { layout ->
                        val lines = JSONArray((0 until layout.lineCount).map { line -> JSONObject()
                            .put("line",line).put("top",layout.getLineTop(line)).put("bottom",layout.getLineBottom(line))
                            .put("baseline",layout.getLineBaseline(line)) })
                        File(filesDir,"quote-experiment-lines.json").writeText(lines.toString(2))
                    }
                }
                var tested = 0; var mismatch = 0; var maximum = 0
                val testedGlyphs = JSONArray()
                glyphs.forEachIndexed { index, g ->
                    // Color Emoji are self-colored and intentionally do not use a brush.
                            if (text.substring(g.start,g.end).codePoints().anyMatch { it in 0x1F000..0x1FAFF }) return@forEachIndexed
                    val color = colors.getOrNull(index)?.toArgb() ?: return@forEachIndexed
                    var samples = 0; var glyphMismatch = 0; var glyphMaximum = 0
                    var example: JSONObject? = null
                    for (y in ceil(actualOrigin.y + g.bounds.top).toInt() until floor(actualOrigin.y + g.bounds.bottom).toInt())
                        for (x in ceil(actualOrigin.x + g.bounds.left).toInt() until floor(actualOrigin.x + g.bounds.right).toInt()) {
                            if (x !in 0 until white.width || y !in 0 until white.height) continue
                            val w = white.getPixel(x,y)
                            val id=index+1
                            val label=0xFF0000FF.toInt() or ((id%8*32) shl 16) or ((id/8*32) shl 8)
                            // Encoded identities reject ink belonging to a
                            // neighboring/overhanging glyph inside this cell.
                            if (listOf(0,8,16).any { abs((w ushr it and 255)-(label ushr it and 255)) > 1 }) continue
                            val actual = colored.getPixel(x,y)
                            val error = listOf(0,8,16).maxOf { abs((color ushr it and 255) - (actual ushr it and 255)) }
                            maximum = maxOf(maximum,error); if (error > 6) mismatch++
                            glyphMaximum = maxOf(glyphMaximum,error)
                            if (error > 6) { glyphMismatch++; if (example == null) example = JSONObject()
                                .put("x",x).put("y",y).put("expected",color).put("actual",actual) }
                            samples++; tested++
                        }
                    testedGlyphs.put(JSONObject().put("text",text.substring(g.start,g.end)).put("samples",samples)
                        .put("mismatch",glyphMismatch).put("maxRgbError",glyphMaximum).put("example",example))
                }
                cases.put(JSONObject().put("shiftDp",position).put("samples",tested).put("mismatch",mismatch)
                    .put("maxRgbError",maximum).put("glyphs",testedGlyphs))
                colored.recycle(); white.recycle()
            }
            mask = false
            val combined = b.glyphs.any { text.substring(it.start,it.end) == "a\u0308" }
            val passed = (0 until cases.length()).all { cases.getJSONObject(it).getInt("samples") > 1000 &&
                cases.getJSONObject(it).getInt("mismatch") == 0 } && combined
            val report = JSONObject().put("passed",passed).put("backend",if(b.usesAgsl) "AGSL" else "TEXTURE")
                .put("combiningClusterIntact",combined).put("cases",cases).put("shaderSize",b.shaderSize.toString())
            File(filesDir,"quote-glyph-results.json").writeText(report.toString(2))
            status = "GLYPH CHECK / ${if(passed) "PASS" else "FAIL"} / ${report.getString("backend")}"
        }
    }
}
