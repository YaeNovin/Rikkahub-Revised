package me.rerere.rikkahub

import android.os.SystemClock
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Installs the bundled real wallpaper into app-private storage without opening the photo picker. */
@RunWith(AndroidJUnit4::class)
class QuoteReferenceBackgroundDeviceTest {
    @Test
    fun setBundledReferenceAsAppBackgroundAndOpenGradientRegression() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        check(target.packageName.endsWith(".debug")) { "This visual fixture is only for the standalone Debug package" }

        val reference = File(target.filesDir, "quote-reference.jpeg")
        instrumentation.context.assets.open("qa/quote-reference.jpg").use { source ->
            reference.outputStream().use(source::copyTo)
        }
        assertTrue(reference.isFile && reference.length() > 0)

        val component = "${target.packageName}/${BackdropAppearanceRegressionActivity::class.java.name}"
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(
                "am start -W -n $component --es scenario quotes --ez real true",
            ),
        ).use { it.readBytes() }
        // Allow the production background loader and the palette capture to settle for visual inspection.
        SystemClock.sleep(2_000)
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
        assertTrue(screenshot.width >= 1000 && screenshot.height >= 2000)
        var brightPixels = 0
        var blueDominantPixels = 0
        for (y in 220 until minOf(370, screenshot.height)) {
            for (x in 40 until minOf(1210, screenshot.width)) {
                val pixel = screenshot.getPixel(x, y)
                val red = android.graphics.Color.red(pixel)
                val green = android.graphics.Color.green(pixel)
                val blue = android.graphics.Color.blue(pixel)
                if (red + green + blue > 500) {
                    brightPixels++
                    if (blue - red > 18) blueDominantPixels++
                }
            }
        }
        // The real reference image contains blue and warm regions. A gradient quote
        // must retain a measurable blue text segment instead of falling back to one
        // uniform foreground color across the first rendered row.
        assertTrue("reference background/text was not rendered", brightPixels > 1_000)
        assertTrue("gradient text did not sample the reference image", blueDominantPixels > 50)
        val output = File(target.filesDir, "qa/quote-reference-gradient.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
        assertTrue(output.isFile && output.length() > 0)
    }
}
