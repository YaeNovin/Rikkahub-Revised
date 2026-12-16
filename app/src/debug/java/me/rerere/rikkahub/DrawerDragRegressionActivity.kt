package me.rerere.rikkahub

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import me.rerere.rikkahub.data.datastore.BackgroundSurfaceStyle
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.components.ui.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.pages.chat.openWhenReady
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/** Held drags exercise Closed/Closed intermediate positions, never real chats. */
class DrawerDragRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme=darkColorScheme()) { Probe() } }
    }

    private suspend fun capture(): Bitmap = suspendCancellableCoroutine { c ->
        val bitmap=Bitmap.createBitmap(window.decorView.width,window.decorView.height,Bitmap.Config.ARGB_8888)
        PixelCopy.request(window,bitmap,{ status ->
            if(c.isActive) c.resumeWith(if(status==PixelCopy.SUCCESS) Result.success(bitmap)
                else Result.failure(IllegalStateException("PixelCopy $status"))) else bitmap.recycle()
        },Handler(Looper.getMainLooper()))
    }

    @Composable private fun Probe() {
        val page=rememberGlassBackdrop()
        val drawer=rememberDrawerState(DrawerValue.Closed)
        var width by remember { mutableIntStateOf(0) }
        var height by remember { mutableIntStateOf(0) }
        var status by remember { mutableStateOf("Preparing held drawer checks") }
        val material=BackgroundSurfaceStyle.entries.firstOrNull { it.name==intent.getStringExtra("material") }
            ?: BackgroundSurfaceStyle.ACRYLIC
        CompositionLocalProvider(LocalSettings provides Settings()) {
            ModalNavigationDrawer(drawerState=drawer,drawerContent={
                ModalDrawerSheet(drawerContainerColor=Color.Transparent,windowInsets=WindowInsets(0,0,0,0),
                    modifier=Modifier.width(300.dp).onSizeChanged { width=it.width }) {
                    IsolatedAppearanceSurface(material,0f,0f,Modifier.fillMaxSize(),
                        backgroundRendering=IsolatedBackgroundRendering.INDEPENDENT,overlayScene=page) { }
                }
            }) {
                Box(Modifier.fillMaxSize().onSizeChanged { height=it.height }.glassBackdropSource(page)
                    .background(Color(0xFFDD3020))) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp)) {
                        Text(status,color=Color.White)
                        Box(Modifier.size(100.dp).background(Color.Green))
                    }
                }
            }
        }
        LaunchedEffect(width,height) {
            if(width<=0 || height<=0) return@LaunchedEffect
            delay(500)
            val reports=JSONArray()
            var down=0L
            fun touch(action: Int,x: Float,y: Float) {
                val now=SystemClock.uptimeMillis()
                if(action==MotionEvent.ACTION_DOWN) down=now
                val event=MotionEvent.obtain(down,now,action,x,y,0)
                window.decorView.dispatchTouchEvent(event); event.recycle()
            }
            val y=height*.65f
            suspend fun sample(direction: String,fraction: Float) {
                delay(140)
                val visible=(width+drawer.currentOffset).coerceIn(0f,width.toFloat())
                val screenshot=capture()
                val x=(visible*.5f).roundToInt().coerceIn(2,screenshot.width-2)
                val pixel=screenshot.getPixel(x,y.roundToInt())
                val red=pixel ushr 16 and 255; val green=pixel ushr 8 and 255; val blue=pixel and 255
                reports.put(JSONObject().put("direction",direction).put("fraction",fraction)
                    .put("offset",drawer.currentOffset).put("current",drawer.currentValue.name)
                    .put("target",drawer.targetValue.name).put("sourceReady",page.layer!=null)
                    .put("visibleWidth",visible).put("pixel",pixel)
                    .put("passed",visible>10 && red>green+70 && red>blue+70))
                File(filesDir,"drawer-$direction-$fraction.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG,100,it)
                }
                screenshot.recycle()
            }
            touch(MotionEvent.ACTION_DOWN,4f,y)
            for(f in listOf(.18f,.40f,.70f,.94f)) {
                touch(MotionEvent.ACTION_MOVE,4+width*f,y); sample("opening",f)
            }
            touch(MotionEvent.ACTION_UP,4+width*.94f,y)
            drawer.openWhenReady(); delay(250)
            val start=width-8f
            touch(MotionEvent.ACTION_DOWN,start,y)
            for(f in listOf(.18f,.40f,.70f)) {
                touch(MotionEvent.ACTION_MOVE,start-width*f,y); sample("closing",f)
            }
            touch(MotionEvent.ACTION_UP,start-width*.70f,y)
            // The gesture's settle animation owns DrawerState's mutation lock.
            // Do not compete with it (which cancels this reporting coroutine).
            val passed=(0 until reports.length()).all { reports.getJSONObject(it).getBoolean("passed") }
            File(filesDir,"drawer-drag-results.json").writeText(JSONObject().put("passed",passed)
                .put("material",material.name).put("cases",reports).toString(2))
            status="DRAWER CHECK / ${if(passed) "PASS" else "FAIL"}"
        }
    }
}
