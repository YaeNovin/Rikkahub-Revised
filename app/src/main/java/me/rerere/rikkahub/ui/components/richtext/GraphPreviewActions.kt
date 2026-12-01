package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.ui.hooks.rememberAppResources

import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Download01
import me.rerere.hugeicons.stroke.View
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.webview.rememberWebPreviewLauncher
import me.rerere.rikkahub.ui.context.LocalToaster

/** Match Mermaid's preview/image actions. Header download continues to save the original source. */
@Composable
internal fun GraphSnapshotAction(view: WebView?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val appResources by rememberAppResources()
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val saveImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri == null) { saving = false } else {
            val renderer = view
            scope.launch {
                var bitmap: Bitmap? = null
                try {
                    require(renderer != null && renderer.isAttachedToWindow && renderer.width > 0 && renderer.height > 0)
                    // Prepare only after the file picker returns. Cancellation must leave
                    // live controls, animation and the current viewport untouched.
                    val prepared = kotlinx.coroutines.withTimeoutOrNull(10_000) {
                        val ready = renderer.snapshotJavaScript("""
                            (function(){
                              if(document.readyState!=='complete'||window.__rikkaRenderStatus==='loading'||window.__rikkaRenderStatus==='error')return false;
                              if(typeof window.rikkaPrepareExport==='function')window.rikkaPrepareExport('snapshot');
                              return true;
                            })()
                        """.trimIndent())
                        check(ready == "true") { "Preview is not ready" }
                        val canvasSnapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            context.assets.open("html/canvas-snapshot.js").bufferedReader().use { it.readText() }
                        }
                        renderer.snapshotJavaScript(canvasSnapshot)
                        renderer.snapshotJavaScript("window.rikkaCanvasSnapshot.prepare();")
                        while (true) {
                            when (renderer.snapshotJavaScript("window.rikkaCanvasSnapshot.status")) {
                                "\"ready\"" -> break
                                "\"pending\"" -> delay(25)
                                else -> error("Canvas snapshot failed")
                            }
                        }
                        suspendCancellableCoroutine<Unit> { continuation ->
                            renderer.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                                override fun onComplete(requestId: Long) {
                                    if (continuation.isActive) continuation.resume(Unit)
                                }
                            })
                        }
                    }
                    check(prepared != null) { "Canvas snapshot timed out" }
                    val scale = minOf(1f, kotlin.math.sqrt(4_000_000f / (renderer.width.toLong() * renderer.height)))
                    val image = Bitmap.createBitmap((renderer.width * scale).toInt().coerceAtLeast(1), (renderer.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bitmap = image
                    val canvas = Canvas(image)
                    canvas.scale(scale, scale)
                    renderer.draw(canvas)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                            check(image.compress(Bitmap.CompressFormat.PNG, 100, output))
                        }
                    }
                    toaster.show(appResources.getString(R.string.mermaid_export_success), type = ToastType.Success)
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    toaster.show(appResources.getString(R.string.mermaid_export_failed), type = ToastType.Error)
                } finally {
                    renderer?.evaluateJavascript("window.rikkaCanvasSnapshot?.restore();if(typeof window.rikkaFinishExport==='function')window.rikkaFinishExport('snapshot');", null)
                    bitmap?.recycle(); saving = false
                }
            }
        }
    }
    IconButton(modifier = modifier, enabled = view != null && !saving, onClick = {
            val renderer = view ?: return@IconButton
            saving = true
            renderer.evaluateJavascript("document.readyState === 'complete' && window.__rikkaRenderStatus !== 'loading' && window.__rikkaRenderStatus !== 'error';") { ready ->
                if (ready != "true" || !renderer.isAttachedToWindow) {
                    saving = false
                    toaster.show("图形尚未完成渲染，请稍后重试。", type = ToastType.Error)
                } else saveImage.launch("graph_${System.currentTimeMillis()}.png")
            }
        }) {
            Icon(HugeIcons.Download01, "保存当前图形预览")
        }
}

/** Shared image actions on cards and fullscreen previews. */
@Composable
internal fun GraphPreviewActions(html: String, view: WebView?) {
    val preview = rememberWebPreviewLauncher()
    Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.End) {
        if (html.contains("content=\"music-score\"")) ScorePdfExportAction(view)
        IconButton(onClick = { preview { html } }) {
            Icon(HugeIcons.View, stringResource(R.string.code_block_preview))
        }
        GraphSnapshotAction(view)
    }
}

private suspend fun WebView.snapshotJavaScript(script: String): String = suspendCancellableCoroutine { continuation ->
    evaluateJavascript(script) { value -> if (continuation.isActive) continuation.resume(value) }
}
