package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

/** Returns true when the citation was handled locally; web citations keep their normal action. */
internal val LocalCitationPreviewAction = staticCompositionLocalOf<((String, Rect) -> Boolean)?> { null }

internal fun referenceBubblePosition(anchor: Rect, popup: IntSize, window: IntSize, margin: Int): IntOffset {
    val maxX = (window.width - popup.width - margin).coerceAtLeast(margin)
    val maxY = (window.height - popup.height - margin).coerceAtLeast(margin)
    val x = (anchor.center.x - popup.width / 2f).roundToInt().coerceIn(margin, maxX)
    val below = anchor.bottom.roundToInt() + margin
    val above = anchor.top.roundToInt() - popup.height - margin
    val y = if (below <= maxY) below else above
    return IntOffset(x, y.coerceIn(margin, maxY))
}

@Composable
internal fun ReferenceBubble(
    anchor: Rect,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val parentScene = me.rerere.rikkahub.ui.components.ui.rememberOverlaySceneSource()
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    val position = remember(anchor, margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
                referenceBubblePosition(anchor, popupContentSize, windowSize, margin)
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true)) {
        CompositionLocalProvider(me.rerere.rikkahub.ui.components.ui.LocalOverlaySceneSource provides parentScene) {
        me.rerere.rikkahub.ui.components.ui.IsolatedOverlaySurface(shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 320.dp).shadow(8.dp, RoundedCornerShape(16.dp)).testTag("reference-bubble")) {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                content()
            }
        }
        }
    }
}
