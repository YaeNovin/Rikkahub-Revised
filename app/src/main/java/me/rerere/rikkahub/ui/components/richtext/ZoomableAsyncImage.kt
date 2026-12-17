package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import me.rerere.rikkahub.utils.openUrl
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.placeholder
import coil3.imageLoader
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import me.rerere.common.android.Logging
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ui.ImagePreviewDialog
import me.rerere.rikkahub.ui.components.ui.LocalExportContext
import me.rerere.rikkahub.ui.modifier.shimmer
import me.rerere.rikkahub.ui.theme.LocalDarkMode

/** Only URLs supplied by the search tool may bypass Markdown's click-to-load policy. */
internal val LocalSearchImageUrls = compositionLocalOf<Set<String>> { emptySet() }

@Composable
fun ZoomableAsyncImage(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    respectIntrinsicSize: Boolean = false,
    maxDisplayWidthDp: Float = 360f,
    maxDisplayHeightDp: Float = 280f,
    linkUrl: String? = null,
    requestedWidthDp: Float? = null,
    requestedHeightDp: Float? = null,
    autoLoad: Boolean = false,
) {
    var showImageViewer by remember(model) { mutableStateOf(false) }
    var intrinsicSize by remember(model) { mutableStateOf(Size.Unspecified) }
    val context = LocalContext.current
    val placeholder = if(LocalDarkMode.current) R.drawable.placeholder_dark else R.drawable.placeholder
    val export = LocalExportContext.current
    val badge = isCompactBadgeImage(model, intrinsicSize)
    val sourceBadge = isBadgeImage(model)
    val automatic = autoLoad || (model != null && model in LocalSearchImageUrls.current)
    val targetLink = safeImageLink(linkUrl)
    val remote = safeImageLink(model) != null
    // Coil checks memory/disk first, then fetches automatically only for explicitly
    // marked search images. Export stays cache-only and ordinary Markdown stays manual.
    var networkAllowed by remember(model, automatic, export) {
        mutableStateOf(!remote || (automatic && !export))
    }
    val showLinkActions = LocalLinkActionHandler.current
    var retry by remember(model) { mutableIntStateOf(0) }
    var loading by remember(model, retry, automatic, export) { mutableStateOf(true) }
    var failure by remember(model, retry, automatic, export) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun loadImage() {
        if (loading) return
        loading = true
        scope.launch {
            if (networkAllowed && remote) withContext(Dispatchers.IO) {
                // A manual retry may follow a cached HTTP-200 HTML error. Invalidate that response once.
                runCatching { context.imageLoader.diskCache?.remove(model.orEmpty()) }
            }
            networkAllowed = true
            retry++
        }
    }
    val coilModel = remember(context, model, placeholder, export, respectIntrinsicSize, sourceBadge, retry, networkAllowed) {
        ImageRequest.Builder(context)
            .data(model)
            .apply {
                if (remote && (export || !networkAllowed)) fetcherFactory(CacheOnlyImageFetcher)
                if (!sourceBadge) placeholder(placeholder)
                // Preserve CSS pixel dimensions; drawing vectors at the final
                // canvas scale also keeps high-density badge text crisp.
                if (respectIntrinsicSize || sourceBadge) {
                    decoderFactory(IntrinsicSvgDecoderFactory)
                    memoryCacheKey("inline-css-image:v3:$model")
                }
                if (sourceBadge) size(coil3.size.Size.ORIGINAL)
            }
            .crossfade(false)
            // Ordinary Markdown images stay click-to-load. Search tool results carry
            // an explicit source marker and are fetched automatically into Coil's cache.
            .networkCachePolicy(if (export || !networkAllowed) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .allowHardware(!export)
            .build()
    }
    me.rerere.rikkahub.ui.components.ui.AwaitExportRender(loading)
    val displaySize = if (respectIntrinsicSize || badge) {
        requestedInlineImageSize(intrinsicSize, requestedWidthDp, requestedHeightDp, maxDisplayWidthDp, maxDisplayHeightDp)
    } else {
        Size.Unspecified
    }
    val displaySizeModifier = if (displaySize.isUsableImageSize()) {
        Modifier.size(displaySize.width.dp, displaySize.height.dp)
    } else {
        Modifier
    }
    val imageModifier = modifier.then(displaySizeModifier).clip(inlineImageShape(model, intrinsicSize))
        .then(if (badge && !displaySize.isUsableImageSize()) Modifier.widthIn(min = 48.dp, max = maxDisplayWidthDp.dp).heightIn(min = 20.dp, max = 28.dp) else Modifier)
        .combinedClickable(
            onClick = { if (failure != null) loadImage() else if (targetLink != null) context.openUrl(targetLink) else showImageViewer = true },
            onLongClick = {
                if (targetLink != null && showLinkActions != null) showLinkActions(LinkTarget(targetLink, contentDescription.orEmpty()) { showImageViewer = true })
                else showImageViewer = true
            },
            onClickLabel = if (failure != null) "重新加载图片" else if (targetLink != null) "打开图片链接" else "预览图片",
            onLongClickLabel = if (targetLink != null && showLinkActions != null) "链接操作" else "放大预览图片",
        )
    if (failure != null) {
        Text(
            text = listOfNotNull(contentDescription?.takeIf { it.isNotBlank() }, failure,
                if (remote && !networkAllowed) "点击加载图片" else "点击重试").joinToString(" · "),
            // Do not squeeze an error + retry control into a 20dp badge or reuse its last successful size.
            modifier = modifier.widthIn(min = 48.dp, max = maxDisplayWidthDp.dp)
                .combinedClickable(onClick = ::loadImage, onLongClick = { showImageViewer = true }, onClickLabel = "加载图片")
                .padding(4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    else AsyncImage(
        model = coilModel,
        contentDescription = contentDescription,
        modifier = imageModifier.semantics { stateDescription = if (loading) "图片加载中" else "图片已加载" }
            .shimmer(isLoading = loading && !export),
        contentScale = contentScale,
        alpha = alpha,
        alignment = alignment,
        onLoading = {
            loading = true
            failure = null
        },
        onSuccess = { state ->
            loading = false
            intrinsicSize = state.painter.intrinsicSize
        },
        onError = { state ->
            loading = false
            failure = if (remote && !networkAllowed) "远程图片尚未加载" else inlineImageFailureReason(state.result.throwable)
            if (!remote || networkAllowed) {
                val details = inlineImageFailureDetails(model, state.result.throwable)
                scope.launch(Dispatchers.IO) {
                    Logging.logError(name = "聊天图片加载失败", summary = inlineImageFailureReason(state.result.throwable),
                        details = details, tag = "INLINE_IMAGE")
                }
            }
        },
    )
    if (showImageViewer) {
        ImagePreviewDialog(
            images = listOf(model ?: ""),
            initialSizes = listOf(intrinsicSize),
            badgePreview = badge,
        ) {
            showImageViewer = false
        }
    }
}

internal fun inlineImageDisplaySizeDp(
    intrinsicSize: Size,
    maxWidthDp: Float = 360f,
    maxHeightDp: Float = 280f,
): Size {
    if (!intrinsicSize.isUsableImageSize()) return Size.Unspecified
    val scale = minOf(
        1f,
        maxWidthDp / intrinsicSize.width,
        maxHeightDp / intrinsicSize.height,
    )
    return Size(intrinsicSize.width * scale, intrinsicSize.height * scale)
}

private fun Size.isUsableImageSize(): Boolean =
    width.isFinite() && height.isFinite() && width > 0f && height > 0f
