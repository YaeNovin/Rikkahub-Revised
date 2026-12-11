package me.rerere.rikkahub.ui.components.ui

import me.rerere.rikkahub.ui.hooks.rememberAppResources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import coil3.request.ImageRequest
import me.rerere.rikkahub.ui.components.richtext.IntrinsicSvgDecoderFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.AsyncImagePainter
import com.dokar.sonner.ToastType
import com.jvziyaoyao.scale.image.pager.ImagePager
import com.jvziyaoyao.scale.zoomable.pager.rememberZoomablePagerState
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Download01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.service.formatUserFacingError
import me.rerere.rikkahub.ui.context.LocalToaster
import org.koin.compose.koinInject

@Composable
fun ImagePreviewDialog(
    images: List<String>,
    initialSizes: List<Size> = emptyList(),
    topEndAction: (@Composable () -> Unit)? = null,
    badgePreview: Boolean = false,
    overlayContent: (@Composable () -> Unit)? = null,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val appResources by rememberAppResources()
    val filesManager: FilesManager = koinInject()
    val state = rememberZoomablePagerState { images.size }
    val toaster = LocalToaster.current
    val lifecycleOwner = LocalLifecycleOwner.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        OverlaySceneScope {
        Box(modifier = Modifier.fillMaxSize().then(if (badgePreview) Modifier.background(Color(0xFF202124)) else Modifier)) {
            ImagePager(
                modifier = Modifier.fillMaxSize(),
                pagerState = state,
                imageLoader = { index ->
                    val request = remember(images[index], badgePreview) {
                        ImageRequest.Builder(context).data(images[index]).apply {
                            if (badgePreview) {
                                decoderFactory(IntrinsicSvgDecoderFactory)
                                memoryCacheKey("badge-preview:v3:${images[index]}")
                            }
                        }.build()
                    }
                    val painter = rememberAsyncImagePainter(request)
                    val painterState by painter.state.collectAsState()
                    val loadedSize = (painterState as? AsyncImagePainter.State.Success)
                        ?.painter
                        ?.intrinsicSize
                        ?: painter.intrinsicSize
                    val knownSize = initialSizes.getOrNull(index)
                        ?.takeIf(Size::isUsableImageSize)
                        ?: loadedSize
                    return@ImagePager Pair(painter, previewCanvasSize(knownSize))
                },
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(1f)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        lifecycleOwner.lifecycleScope.launch {
                            runCatching {
                                toaster.show(appResources.getString(R.string.image_preview_saving))
                                val imgUrl = images[state.currentPage]
                                if (badgePreview) me.rerere.rikkahub.ui.components.richtext.saveBadgeImage(context, imgUrl)
                                else filesManager.saveMessageImage(context, imgUrl)
                                toaster.show(
                                    message = appResources.getString(R.string.imggen_page_image_saved_success),
                                    type = ToastType.Success,
                                )
                            }.onFailure {
                                if (it is kotlinx.coroutines.CancellationException) throw it
                                it.printStackTrace()
                                toaster.show(
                                    message = context.formatUserFacingError(it),
                                    type = ToastType.Error
                                )
                            }
                        }
                    }
                ) {
                    Icon(HugeIcons.Download01, null, tint = Color.White)
                }
            }

            if (topEndAction != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .zIndex(1f)
                        .padding(8.dp),
                ) {
                    topEndAction()
                }
            }
        }
        // Nested dialogs inherit the fullscreen image's window as their scene.
        // Rendering them beside this Dialog would capture the underlying page.
        overlayContent?.invoke()
        }
    }
}

internal fun previewCanvasSize(
    intrinsicSize: Size,
    targetLongEdge: Float = 1080f,
): Size {
    val width = intrinsicSize.width
    val height = intrinsicSize.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
        return Size(targetLongEdge, targetLongEdge)
    }
    val scale = (targetLongEdge / maxOf(width, height)).coerceAtLeast(1f)
    return Size(width * scale, height * scale)
}

private fun Size.isUsableImageSize(): Boolean =
    width.isFinite() && height.isFinite() && width > 0f && height > 0f
