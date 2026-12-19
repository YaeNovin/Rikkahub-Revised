package me.rerere.rikkahub

import android.os.SystemClock
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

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
        val light = InstrumentationRegistry.getArguments().getString("light") == "true"
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(
                "am start -W -n $component --es scenario quotes --ez real true --ez light $light",
            ),
        ).use { it.readBytes() }
        // Pixel colors alone can mistake blue wallpaper for a successful quote.
        // Inspect the actual production Markdown brushes before taking evidence.
        val snapshots = JSONArray()
        fun snapshot(label: String): JSONObject {
            var result = JSONObject()
            instrumentation.runOnMainSync {
                val brushes = QuoteProbeDiagnostics.brushes
                result = JSONObject().put("label", label).put("brushes", brushes.size)
                    .put("active", brushes.count { it.lastDrawUsedGradient })
                    .put("layoutMismatch", brushes.count { it.layoutMismatch })
                    .put("maskReady", brushes.count { it.maskLayout != null })
                    .put("pipeline", JSONArray(QuoteProbeDiagnostics.events.map { (time, stage) ->
                        JSONObject().put("timeMs", time).put("stage", stage)
                    }))
            }
            return result
        }
        val started = SystemClock.uptimeMillis()
        val deadline = started + 60_000
        while (SystemClock.uptimeMillis() < deadline && snapshot("waiting").getInt("active") < 2) SystemClock.sleep(200)
        val firstGradientMs = SystemClock.uptimeMillis() - started
        snapshots.put(snapshot("before-scroll"))
        for ((from, to) in listOf(1700 to 700, 700 to 1700)) {
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input swipe 600 $from 600 $to 280")).use { it.readBytes() }
            SystemClock.sleep(600)
            snapshots.put(snapshot("scroll-$from-$to"))
        }
        while (SystemClock.uptimeMillis() < deadline && QuoteProbeDiagnostics.events.none { it.second == "gradient-ready" }) SystemClock.sleep(200)
        SystemClock.sleep(400) // Complete the preview-to-full crossfade before capturing pixels.
        snapshots.put(snapshot("full-precision"))
        val metrics = File(target.filesDir, "qa/quote-reference-production.json")
        metrics.parentFile?.mkdirs()
        metrics.writeText(JSONObject().put("versionName", target.packageManager.getPackageInfo(target.packageName, 0).versionName).put("light", light)
            .put("firstGradientMs", firstGradientMs).put("elapsedMs", SystemClock.uptimeMillis() - started).put("snapshots", snapshots).toString(2))
        assertTrue("full precision was never reached", QuoteProbeDiagnostics.events.any { it.second == "gradient-ready" })
        assertTrue("bundled table did not load: ${snapshots.getJSONObject(0)}",
            QuoteProbeDiagnostics.events.any { it.second == "lut-asset-loaded" })
        for (index in 0 until snapshots.length()) {
            val sample = snapshots.getJSONObject(index)
            assertTrue("production quote fell back: $sample", sample.getInt("active") >= 2)
            assertTrue("production mask layout mismatch: $sample", sample.getInt("layoutMismatch") == 0)
        }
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
