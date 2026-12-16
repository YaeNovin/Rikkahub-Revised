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
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.ui.components.ui.GlassBackdrop
import me.rerere.rikkahub.ui.components.ui.glassScreenScale
import me.rerere.rikkahub.ui.theme.*
import me.rerere.rikkahub.utils.textClusterRanges
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Three GPU passes: production gradient, original white TextPaint, and white
 * mask. PixelCopy is compared with independent CPU bilinear texture sampling.
 * No private text padding, baselines, or glyph-cell IDs enter color prediction. */
class QuoteGradientRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { if(intent.getBooleanExtra("cache",false)) CacheProbe() else Probe() } }
    }
    @Composable private fun CacheProbe() {
        var status by remember { mutableStateOf("Preparing concurrent gradient checks") }
        Text(status,modifier=Modifier.padding(24.dp))
        LaunchedEffect(Unit) {
            val bitmap=Bitmap.createBitmap(IntArray(240*480) { i ->
                if(i%240<120) 0xFFB7A79F.toInt() else 0xFF407CAA.toInt()
            },240,480,Bitmap.Config.ARGB_8888)
            val geometry=GlassBackdrop().apply { size=IntSize(1260,2800) }
            val owner=SpatialQuotePalette(bitmap.asImageBitmap(),MaterialQuoteLut.get(),Color.Black,Color.Magenta,geometry)
            try {
                owner.glyphSampler()
                val results=withTimeout(120_000) {
                    val sampler=owner.glyphSampler()
                    listOf(false,true).flatMap { sameTint -> supervisorScope {
                        (0..5).map { i -> async {
                            val tint=if(sameTint) Color.Transparent else Color(i/6f,.3f,.6f,.15f)
                            val em=if(sameTint) 30f+i*40f else 60f
                            val result=JSONObject().put("request",i).put("sameTint",sameTint)
                            try {
                                val texture=owner.gradient(tint,em).bitmap
                                val radius=quoteGradientRadius(em,geometry.size.width,sampler.width)
                                val sample=quoteGradientSample(sampler,120.5f,240.5f,radius.toFloat())
                                val expected=continuousQuoteRgb(sample.mean,
                                    sample.mean.mix(QuoteRgb.fromColor(tint),tint.alpha.toDouble()).luminance(),
                                    quoteCam16(QuoteRgb.fromColor(Color.Magenta)).first,MaterialQuoteLut.get(),true,
                                    sample.deviation*sample.deviation*2*(1-tint.alpha)).toColor().toArgb()
                                val actual=texture.getPixel(120,240)
                                val error=listOf(0,8,16).maxOf { abs((expected ushr it and 255)-(actual ushr it and 255)) }
                                result.put("passed",error<=1).put("maxRgbError",error).put("radius",radius)
                            } catch(error:Exception) { result.put("passed",false).put("error",error.javaClass.simpleName) }
                            result
                        } }.awaitAll()
                    } }
                }
                val passed=results.all { it.getBoolean("passed") }
                File(filesDir,"quote-cache-results.json").writeText(JSONObject().put("passed",passed)
                    .put("cases",JSONArray(results)).toString(2))
                status="CONCURRENT GRADIENT / ${if(passed) "PASS" else "FAIL"}"
            } finally { owner.close() }
        }
    }
    private suspend fun capture(): Bitmap = suspendCancellableCoroutine { c ->
        val bitmap=Bitmap.createBitmap(window.decorView.width,window.decorView.height,Bitmap.Config.ARGB_8888)
        PixelCopy.request(window,bitmap,{ status ->
            if (c.isActive) c.resumeWith(if(status == PixelCopy.SUCCESS) Result.success(bitmap)
                else Result.failure(IllegalStateException("PixelCopy $status"))) else bitmap.recycle()
        },Handler(Looper.getMainLooper()))
    }
    @Composable private fun Probe() {
        var brush by remember { mutableStateOf<QuoteMaskBrush?>(null) }
        var field by remember { mutableStateOf<QuoteGradientField?>(null) }
        var pass by remember { mutableIntStateOf(0) }
        var shift by remember { mutableFloatStateOf(0f) }
        var zoom by remember { mutableFloatStateOf(1f) }
        var padded by remember { mutableStateOf(true) }
        var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var actualOrigin by remember { mutableStateOf(Offset.Zero) }
        var actualScale by remember { mutableStateOf(Offset(1f,1f)) }
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        var viewportTop by remember { mutableFloatStateOf(0f) }
        var status by remember { mutableStateOf("Preparing gradient checks") }
        val geometry=remember { GlassBackdrop().apply {
            origin=Offset(13.25f,29.5f); screenScale=Offset(1.1f,1.15f)
            size=IntSize(resources.displayMetrics.widthPixels,resources.displayMetrics.heightPixels)
            if(intent.getBooleanExtra("inset",false)) {
                origin=Offset(250.25f,300.5f); screenScale=Offset(.8f,.7f)
                size=IntSize(500,600)
            }
        } }
        LaunchedEffect(Unit) {
            val bitmap=Bitmap.createBitmap(IntArray(256*512) { i ->
                val x=i%256; val y=i/256
                if (intent.getBooleanExtra("gray",false)) {
                    val gray=32+x*223/255
                    (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
                } else if (intent.getBooleanExtra("photo",false)) 0xFF204070.toInt()
                else if (x<128) (if(y%128<64) 0xFF163878.toInt() else 0xFF754015.toInt())
                else (if(y%128<64) 0xFFD06020.toInt() else 0xFF20785F.toInt())
            },256,512,Bitmap.Config.ARGB_8888)
            val source=if(intent.getBooleanExtra("photo",false)) {
                android.graphics.BitmapFactory.decodeFile(File(filesDir,"quote-reference.jpeg").absolutePath)
                    ?: error("Missing local quote reference image")
            } else bitmap
            // Let the production sampler bound the original image. A separate
            // 256px fixture resize erased exactly the small features under test.
            File(filesDir,"quote-gradient-source.png").outputStream().use { source.compress(Bitmap.CompressFormat.PNG,100,it) }
            val owner=SpatialQuotePalette(source.asImageBitmap(),MaterialQuoteLut.get(),Color.Black,Color.Magenta,geometry,
                preferLight=!intent.getBooleanExtra("darkInk",false))
            try {
                val texture=owner.gradient(Color.Transparent,intent.getFloatExtra("em",150f))
                field=texture; brush=QuoteMaskBrush(android.graphics.Color.WHITE,texture,geometry,window.decorView)
                File(filesDir,"quote-gradient-field.png").outputStream().use { texture.bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            } finally { owner.close() }
        }
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(12.dp)) {
            Text(status,color=Color.White,fontSize=12.sp)
            Spacer(Modifier.height(12.dp))
            brush?.let { b ->
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onGloballyPositioned {
                    viewportTop=it.positionOnScreen().y
                }) {
                val text=remember(b) { buildAnnotatedString {
                    append("KEEP 田田田田\né a\u0308 ffi العربية\n区域😀→𠮷\n")
                    appendInlineContent("object","◻")
                    append(" 引用 link")
                    if(intent.getBooleanExtra("long",false)) repeat(80) { append("\n长段落区域田田田田，渐变不会回退纯色。") }
                    val plain=toAnnotatedString().text
                    b.ranges(plain,5,length).forEach { addStyle(SpanStyle(brush=b),it.first,it.last+1) }
                    val start=plain.indexOf("link")
                    addLink(LinkAnnotation.Url("https://example.invalid",TextLinkStyles(SpanStyle(fontWeight=FontWeight.Bold))),start,length)
                } }
                Text(text,color=Color.Green,fontSize=42.sp,lineHeight=42.sp,fontWeight=FontWeight.Bold,
                    style=TextStyle(platformStyle=PlatformTextStyle(includeFontPadding=padded),
                        lineHeightStyle=LineHeightStyle(LineHeightStyle.Alignment.Center,LineHeightStyle.Trim.None)),
                    inlineContent=mapOf("object" to InlineTextContent(Placeholder(1.em,1.em,PlaceholderVerticalAlign.Center)) {
                        Box(Modifier.fillMaxSize().background(Color.Magenta))
                    }),
                    modifier=Modifier.wrapContentHeight(unbounded=true,align=androidx.compose.ui.Alignment.Top)
                        .graphicsLayer { translationY=shift; scaleX=zoom; scaleY=zoom }
                        .padding(start=11.dp,top=7.dp).onGloballyPositioned { coordinates=it }
                        .drawWithContent {
                            val c=coordinates?.takeIf { it.isAttached }
                            if(c != null) {
                                val origin=c.positionOnScreen()
                                val scale=glassScreenScale(origin,c.localToScreen(Offset(c.size.width.toFloat(),0f)),
                                    c.localToScreen(Offset(0f,c.size.height.toFloat())),c.size)
                                actualOrigin=origin; actualScale=scale
                                when(pass) {
                                    1 -> { b.fallback(); drawContent() }
                                    2 -> b.maskLayout?.let { drawText(it) }
                                    else -> b.draw(this,origin,scale) { drawContent() }
                                }
                            } else drawContent()
                        },
                    onTextLayout={ layout=it; b.onLayout(it) })
                }
            }
        }
        LaunchedEffect(brush) {
            val b=brush ?: return@LaunchedEffect
            val texture=field?.bitmap ?: return@LaunchedEffect
            val cases=JSONArray()
            val moves=if(intent.getBooleanExtra("long",false)) listOf(Triple(true,1f,0f),
                Triple(true,1f,-4000.25f),Triple(true,1f,-8000.5f)) else
                listOf(Triple(true,1f,0f),Triple(true,1f,.25f),
                    Triple(true,1f,17.5f),Triple(false,1f,.5f),Triple(true,1.15f,3.25f))
            for ((includePadding,scale,move) in moves) {
                padded=includePadding; zoom=scale; shift=move; pass=0; delay(250)
                val colored=capture(); val origin=actualOrigin; val textScale=actualScale
                pass=1; delay(140); val original=capture()
                pass=2; delay(140); val mask=capture()
                val input=layout!!
                val eligible=b.ranges(input.layoutInput.text.text,5,input.layoutInput.text.length)
                // getOffsetForPosition returns the nearest caret, so the right
                // half of an Emoji can resolve to the following eligible glyph.
                // Reject self-colored glyph cells before checking quote ownership.
                val excluded=input.layoutInput.text.text.textClusterRanges().filter {
                    val cluster=input.layoutInput.text.text.substring(it)
                    cluster.isNotBlank() && !quoteGradientText(cluster)
                }.map { cluster ->
                    val boxes=cluster.map { input.getBoundingBox(it) }
                    androidx.compose.ui.geometry.Rect(boxes.minOf { it.left },boxes.minOf { it.top },
                        boxes.maxOf { it.right },boxes.maxOf { it.bottom })
                }+input.placeholderRects.filterNotNull()
                var tested=0; var wrong=0; var maximum=0; var missing=0; var extra=0
                val colorsByGlyph=mutableMapOf<Int,MutableSet<Int>>()
                // GPU clips own text to this paragraph. Derive screen sampling
                // directly from real pixel centers, independent of production matrix.
                for(y in 0 until colored.height step 2) for(x in 0 until colored.width step 2) {
                    if(y+.5f < viewportTop) continue // The fixture's status label is not quote ink.
                    val w=original.getPixel(x,y); val m=mask.getPixel(x,y)
                    fun white(c: Int)= (c ushr 16 and 255)>250 && (c ushr 8 and 255)>250 && (c and 255)>250
                    if(!white(w) && !white(m)) continue
                    val local=Offset((x+.5f-origin.x)/textScale.x,(y+.5f-origin.y)/textScale.y)
                    if(local.x !in 0f..input.size.width.toFloat() || local.y !in 0f..input.size.height.toFloat()) continue
                    if(excluded.any { it.contains(local) }) continue
                    val offset=input.getOffsetForPosition(local)
                    if(eligible.none { offset in it }) continue
                    if(white(w) && !white(m)) missing++
                    if(white(m) && !white(w)) extra++
                    if(!white(w) || !white(m)) continue
                    val px=(x+.5f-geometry.origin.x)*texture.width/(geometry.size.width*geometry.screenScale.x)-.5f
                    val py=(y+.5f-geometry.origin.y)*texture.height/(geometry.size.height*geometry.screenScale.y)-.5f
                    val expected=bilinear(texture,px,py); val actual=colored.getPixel(x,y)
                    val error=listOf(0,8,16).maxOf { abs((expected ushr it and 255)-(actual ushr it and 255)) }
                    tested++; maximum=maxOf(maximum,error); if(error>5) wrong++
                    colorsByGlyph.getOrPut(offset) { mutableSetOf() }.add(actual)
                }
                val multicolor=colorsByGlyph.count { (_,colors) -> colors.size>8 &&
                    listOf(0,8,16).any { shift -> colors.maxOf { it ushr shift and 255 }-colors.minOf { it ushr shift and 255 }>10 } }
                val result=JSONObject().put("includeFontPadding",includePadding).put("scale",scale).put("shiftPx",move)
                    .put("samples",tested).put("mismatch",wrong).put("maxRgbError",maximum)
                    .put("maskMissing",missing).put("maskExtra",extra).put("multicolorGlyphs",multicolor)
                    .put("layoutMismatch",b.layoutMismatch).put("maskReady",b.maskLayout != null)
                    .put("gradientActive",b.lastDrawUsedGradient).put("paragraphHeight",input.size.height)
                cases.put(result)
                if(cases.length() == 1) for((name,image) in listOf("color" to colored,"original" to original,"mask" to mask))
                    File(filesDir,"quote-gradient-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                colored.recycle(); original.recycle(); mask.recycle()
            }
            val passed=(0 until cases.length()).all { i -> val c=cases.getJSONObject(i)
                c.getInt("samples")>1000 && c.getInt("mismatch")==0 && c.getInt("maskMissing")==0 &&
                    c.getInt("maskExtra")==0 && c.getInt("multicolorGlyphs")>0 && c.getBoolean("maskReady") &&
                    c.getBoolean("gradientActive") }
            val result=JSONObject().put("passed",passed).put("cases",cases)
            File(filesDir,"quote-gradient-results.json").writeText(result.toString(2))
            pass=0; status="GRADIENT CHECK / ${if(passed) "PASS" else "FAIL"}"
        }
    }
    private fun bilinear(bitmap: Bitmap,x: Float,y: Float): Int {
        val xx=x.coerceIn(0f,bitmap.width-1f); val yy=y.coerceIn(0f,bitmap.height-1f)
        val x0=floor(xx).toInt(); val y0=floor(yy).toInt()
        val x1=(x0+1).coerceAtMost(bitmap.width-1); val y1=(y0+1).coerceAtMost(bitmap.height-1)
        var result=0xFF000000.toInt()
        for(s in listOf(0,8,16)) {
            fun c(x: Int,y: Int)=(bitmap.getPixel(x,y) ushr s and 255).toFloat()
            val upper=c(x0,y0)*(1-(xx-x0))+c(x1,y0)*(xx-x0)
            val lower=c(x0,y1)*(1-(xx-x0))+c(x1,y1)*(xx-x0)
            result=result or ((upper*(1-(yy-y0))+lower*(yy-y0)).roundToInt().coerceIn(0,255) shl s)
        }
        return result
    }
}
