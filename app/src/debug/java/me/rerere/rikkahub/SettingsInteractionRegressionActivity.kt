package me.rerere.rikkahub

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.ui.components.ui.GlobalAppBackground
import me.rerere.rikkahub.ui.components.ui.Switch as CompactSwitch
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.pages.chat.AssistantBackground
import me.rerere.rikkahub.ui.pages.setting.QuoteHighlightSettings
import me.rerere.rikkahub.ui.pages.setting.SettingsEditQueue
import me.rerere.rikkahub.ui.theme.*
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File

/** Synthetic state, real preference queue/widgets and background painters. No user settings are edited. */
class SettingsInteractionRegressionActivity : ComponentActivity() {
    private var queue: SettingsEditQueue? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = intent.getBooleanExtra("dark", false)
        val scene = intent.getStringExtra("scenario") ?: "controls"
        val savedFile = File(filesDir, "interaction-fixture-settings.json")
        val initial = if (!intent.getBooleanExtra("reset", true) && savedFile.isFile)
            JsonInstant.decodeFromString<Settings>(savedFile.readText()) else Settings(dynamicColor = false,
                displaySetting = DisplaySetting(showUserAvatar = false, showModelIcon = false, fontSizeRatio = 1f))
        val saved = MutableStateFlow(initial)
        val edits = SettingsEditQueue(lifecycleScope, saved, persist = { transform ->
            delay(180) // Exercise multiple input events while a disk write is pending.
            val value = transform(saved.value)
            savedFile.writeText(JsonInstant.encodeToString(value))
            saved.value = value
        }, onFailure = { throw it })
        queue = edits
        val image = File(filesDir, "interaction-background.png")
        if (scene != "controls") {
            val bitmap = Bitmap.createBitmap(320, 640, Bitmap.Config.ARGB_8888)
            val colors = intArrayOf(0xFFDAA27C.toInt(), 0xFF307FAA.toInt(), 0xFF253B75.toInt(), 0xFFF6C187.toInt())
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width)
                bitmap.setPixel(x, y, colors[(if (y < 320) 0 else 2) + if (x < 160) 0 else 1])
            image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        setContent {
            val live by edits.state.collectAsState()
            val disk by saved.collectAsState()
            var events by remember { mutableIntStateOf(0) }
            val fixture = remember {
                val assistant = Assistant(background = image.toURI().toString(), backgroundOpacity = 1f)
                initial.copy(assistantId = assistant.id, assistants = listOf(assistant),
                    advancedAppearanceSetting = initial.advancedAppearanceSetting.copy(
                        enableGlobalBackground = true, globalBackground = image.toURI().toString(),
                        globalBackgroundOpacity = 1f, globalBackgroundBlurRadius = 0f,
                        pageSurfaceStyle = BackgroundSurfaceStyle.TRANSLUCENT,
                        textColorMode = TextColorMode.APP_BACKGROUND,
                    ))
            }
            RikkahubThemeContent(if (scene == "controls") live else fixture,
                if (dark) ColorMode.DARK else ColorMode.LIGHT, false, false) {
                CompositionLocalProvider(LocalSettings provides if (scene == "controls") live else fixture) {
                    if (scene == "controls") {
                        fun edit(transform: (Settings) -> Settings) { events++; edits.submit(transform) }
                        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                            .safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Preference interaction fixture")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Compact switch")
                                CompactSwitch(live.displaySetting.showUserAvatar, { value -> edit {
                                    it.copy(displaySetting = it.displaySetting.copy(showUserAvatar = value))
                                } }, Modifier.semantics { contentDescription = "compact-switch" })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Material switch")
                                Switch(live.displaySetting.showModelIcon, { value -> edit {
                                    it.copy(displaySetting = it.displaySetting.copy(showModelIcon = value))
                                } }, Modifier.semantics { contentDescription = "material-switch" })
                            }
                            Slider(live.displaySetting.fontSizeRatio, { value -> edit {
                                it.copy(displaySetting = it.displaySetting.copy(fontSizeRatio = value))
                            } }, valueRange = .5f..2f, modifier = Modifier.semantics { contentDescription = "font-slider" })
                            QuoteHighlightSettings(live.displaySetting) { change -> edit {
                                it.copy(displaySetting = change(it.displaySetting))
                            } }
                            Button(onClick = {
                                repeat(51) { edit { it.copy(displaySetting = it.displaySetting.copy(
                                    showUserAvatar = !it.displaySetting.showUserAvatar)) } }
                                repeat(50) { edit { it.copy(displaySetting = it.displaySetting.copy(
                                    showModelIcon = !it.displaySetting.showModelIcon)) } }
                                repeat(20) { index -> edit { it.copy(displaySetting = it.displaySetting.copy(
                                    fontSizeRatio = if (index == 19) 1.75f else .5f + index * .05f)) } }
                            }) { Text("Run queued burst") }
                            Text("Events: $events / settled: ${live == disk}")
                        }
                        SideEffect {
                            File(filesDir, "interaction-fixture-result.json").writeText(buildJsonObject {
                                put("events", events); put("settled", live == disk)
                                put("live", JsonInstant.encodeToJsonElement(live.displaySetting))
                                put("saved", JsonInstant.encodeToJsonElement(disk.displaySetting))
                            }.toString())
                        }
                    } else {
                        val (top, bottom) = backgroundImageScrim(dark)
                        val base = MaterialTheme.colorScheme.background.toArgb()
                        val readability = rememberBackgroundReadability(image.toURI().toString(), 1f, false,
                            overlayTopAlpha = top, overlayBottomAlpha = bottom)
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            if (scene == "assistant") AssistantBackground(fixture, Modifier.fillMaxSize())
                            else GlobalAppBackground(fixture)
                            Box(Modifier.fillMaxSize().semantics { contentDescription = "background-sample" })
                            Text("$scene / ${if (dark) "dark" else "light"}",
                                Modifier.safeDrawingPadding().padding(16.dp), color = readability.foreground)
                        }
                        SideEffect {
                            File(filesDir, "interaction-background-result.json").writeText(buildJsonObject {
                                put("foreground", readability.foreground.toArgb())
                                put("base", base)
                                put("samples", readability.backgrounds.size)
                            }.toString())
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        queue?.close()
        super.onDestroy()
    }
}
