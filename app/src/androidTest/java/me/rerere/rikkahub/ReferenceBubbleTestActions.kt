package me.rerere.rikkahub

import android.os.SystemClock
import android.view.MotionEvent
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry

/** Send a real screen touch outside the popup, including Android's window routing. */
internal fun dismissReferenceBubbleOutside(compose: ComposeTestRule, host: ComponentActivity) {
    compose.waitForIdle()
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    var point: Pair<Int, Int>? = null
    instrumentation.runOnMainSync {
        val popup = WindowInspector.getGlobalWindowViews().last {
            it.isShown && it.javaClass.simpleName == "PopupLayout"
        }
        val popupLocation = IntArray(2).also(popup::getLocationOnScreen)
        val bounds = android.graphics.Rect(popupLocation[0], popupLocation[1],
            popupLocation[0] + popup.width, popupLocation[1] + popup.height)
        val hostBounds = android.graphics.Rect().also(host.window.decorView::getWindowVisibleDisplayFrame)
        val inset = (16 * host.resources.displayMetrics.density).toInt()
        point = listOf(
            hostBounds.centerX() to hostBounds.bottom - inset,
            hostBounds.centerX() to hostBounds.top + inset,
            hostBounds.left + inset to hostBounds.centerY(),
            hostBounds.right - inset to hostBounds.centerY(),
        ).first { (x, y) -> !bounds.contains(x, y) }
    }
    val (x, y) = requireNotNull(point)
    val down = SystemClock.uptimeMillis()
    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        try { check(instrumentation.uiAutomation.injectInputEvent(event, true)) }
        finally { event.recycle() }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("reference-bubble").assertDoesNotExist()
}
