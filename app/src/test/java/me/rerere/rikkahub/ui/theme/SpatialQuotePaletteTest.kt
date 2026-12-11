package me.rerere.rikkahub.ui.theme

import me.rerere.rikkahub.data.datastore.TextColorMode
import org.junit.Assert.*
import org.junit.Test

class SpatialQuotePaletteTest {
    @Test fun `dynamic quotes require a visible image and the app background text mode`() {
        for (mode in TextColorMode.entries) {
            assertEquals(mode == TextColorMode.APP_BACKGROUND, spatialQuotesEnabled(mode, "file:///fixture.png", .8f, false))
            assertFalse(spatialQuotesEnabled(mode, null, 1f, false))
            assertFalse(spatialQuotesEnabled(mode, " ", 1f, false))
            assertFalse(spatialQuotesEnabled(mode, "file:///fixture.png", 0f, false))
            assertFalse(spatialQuotesEnabled(mode, "file:///fixture.png", Float.NaN, false))
            assertFalse(spatialQuotesEnabled(mode, "file:///fixture.png", 1f, true))
            assertFalse(spatialQuotesEnabled(mode, "file:///fixture.png", 1f, false, highlightEnabled = false))
        }
    }

}
