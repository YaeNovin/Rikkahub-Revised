package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class ReferenceBubbleTest {
    @Test fun bubbleStaysWithinViewportAtEveryEdge() {
        val size = IntSize(280, 200)
        val viewport = IntSize(412, 915)
        for (anchor in listOf(Rect(0f, 0f, 20f, 20f), Rect(395f, 890f, 412f, 915f),
            Rect(-10f, -30f, 5f, -5f), Rect(500f, 1000f, 520f, 1030f))) {
            val position = referenceBubblePosition(anchor, size, viewport, 8)
            assertTrue(position.x >= 8); assertTrue(position.x + size.width <= viewport.width - 8)
            assertTrue(position.y >= 8); assertTrue(position.y + size.height <= viewport.height - 8)
        }
    }

    @Test fun aLowCitationPlacesTheBubbleAboveItsAnchor() {
        val position = referenceBubblePosition(Rect(100f, 850f, 120f, 870f), IntSize(280, 200), IntSize(412, 915), 8)
        assertEquals(642, position.y)
    }
}
