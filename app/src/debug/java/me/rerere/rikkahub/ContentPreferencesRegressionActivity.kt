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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.data.db.entity.GenMediaEntity
import me.rerere.rikkahub.ui.components.ui.*
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import com.dokar.sonner.rememberToasterState
import me.rerere.rikkahub.ui.pages.imggen.GeneratedImage
import me.rerere.rikkahub.ui.pages.imggen.GeneratedImagePreviewDialog
import me.rerere.rikkahub.ui.pages.setting.GeminiAudioPreprocessingSettings
import me.rerere.rikkahub.ui.pages.setting.QuoteHighlightSettings
import me.rerere.rikkahub.ui.theme.*
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File

/** Production image preview/details and preference controls, synthetic files only.
 * Never changes account settings or uses a paid image-generation request. */
class ContentPreferencesRegressionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val image=File(filesDir,"content-preview-fixture.png")
        Bitmap.createBitmap(320,700,Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF00E060.toInt())
            image.outputStream().use { compress(Bitmap.CompressFormat.PNG,100,it) }; recycle() }
        val style=BackgroundSurfaceStyle.entries.firstOrNull { it.name==intent.getStringExtra("material") }
            ?: BackgroundSurfaceStyle.ACRYLIC
        val scene=intent.getStringExtra("scenario") ?: "preview"
        val dark=intent.getBooleanExtra("dark",false)
        setContent {
            val toaster=rememberToasterState()
            var display by remember { mutableStateOf(DisplaySetting(preprocessGeminiAudio=true)) }
            val settings=Settings(dynamicColor=false,displaySetting=display,
                advancedAppearanceSetting=AdvancedAppearanceSetting(overlaySurfaceStyle=style,overlaySurfaceOpacity=.28f,
                    enableOverlayPerformanceEffects=intent.getBooleanExtra("effects",false),overlaySurfaceBlurRadius=0f))
            RikkahubThemeContent(settings,if(dark) ColorMode.DARK else ColorMode.LIGHT,false,false) {
                CompositionLocalProvider(LocalSettings provides settings,LocalToaster provides toaster) {
                    if(scene=="settings") Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        QuoteHighlightSettings(display) { update -> display=update(display) }
                        GeminiAudioPreprocessingSettings(display.preprocessGeminiAudio==true) {
                            display=display.copy(preprocessGeminiAudio=it)
                        }
                        Text("模式：${display.quoteHighlightStyle} / 高亮：${display.highlightQuotedText} / 音频：${display.preprocessGeminiAudio}")
                        SideEffect { File(filesDir,"content-preferences-results.json").writeText(JsonInstant.encodeToString(display)) }
                    } else {
                        var open by remember { mutableStateOf(true) }
                        Box(Modifier.fillMaxSize().background(Color.Red)) {
                            Text("UNDERLYING PAGE",fontSize=30.sp,color=Color.White)
                            if(open) GeneratedImagePreviewDialog(
                                image=GeneratedImage(1,"SYNTHETIC IMAGE",image.absolutePath,1L,"fixture-model",width=320,height=700,
                                    type=if(intent.getBooleanExtra("imported",false)) GenMediaEntity.TYPE_IMAGE_IMPORT else GenMediaEntity.TYPE_IMAGE_GENERATION),
                                folderName="fixture",onDismiss={open=false},
                            )
                        }
                    }
                }
            }
        }
    }
}
