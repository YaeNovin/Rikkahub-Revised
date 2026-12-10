package me.rerere.rikkahub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.provider.providers.openai.OpenAIProvider
import me.rerere.rikkahub.data.ai.mcp.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.ImageGenerationRequestState
import me.rerere.rikkahub.data.model.constrained
import me.rerere.rikkahub.ui.components.ai.McpPickerListItem
import me.rerere.rikkahub.ui.context.*
import me.rerere.rikkahub.ui.pages.imggen.ImageGenerationSettingsBottomSheet
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import okhttp3.OkHttpClient
import org.koin.android.ext.android.get
import java.io.File

/** No saved settings, real servers or generation requests. Only present in Debug. */
class BananaMcpPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra("mode") ?: "mcp"
        val dark = intent.getBooleanExtra("dark", false)
        val native = mode == "native"
        val model = Model(modelId = if (native) "gemini-nano-banana-3" else "banana-2.1")
        val constraints = if (native) GoogleProvider(OkHttpClient()).imageGenerationConstraints(ProviderSetting.Google(), model)
            else OpenAIProvider(OkHttpClient()).imageGenerationConstraints(ProviderSetting.OpenAI(baseUrl = "https://api.lk888.ai/v1"), model)
        val server = McpServerConfig.SseTransportServer(commonOptions = McpCommonOptions(name = "Appearance fixture"), url = "https://fixture.invalid/sse")
        val manager = if (mode == "mcp") get<McpManager>() else null
        val record = File(cacheDir, "banana-mcp-fixture-state.json")
        record.writeText("{}")
        setContent {
            val scheme = if (dark) darkColorScheme(surfaceBright = Color(0xFF274D6B))
                else lightColorScheme(surfaceBright = Color(0xFFFCDA80))
            MaterialTheme(colorScheme = scheme) {
                val navigator = remember { Navigator(mutableListOf()) }
                val toaster = com.dokar.sonner.rememberToasterState()
                CompositionLocalProvider(LocalSettings provides Settings(), LocalDarkMode provides dark,
                    LocalNavController provides navigator, LocalToaster provides toaster,
                    LocalGlobalBackgroundActive provides (mode == "mcp"),
                    LocalAppearanceSurfaceOpacityPolicy provides AppearanceSurfaceOpacityPolicy(card = .35f)) {
                    var assistant by remember { mutableStateOf(Assistant()) }
                    var state by remember { mutableStateOf(ImageGenerationRequestState()) }
                    var visible by remember { mutableStateOf(true) }
                    Box(Modifier.fillMaxSize().background(Color(0xFF91318A)).safeDrawingPadding().padding(20.dp)) {
                        if (mode == "mcp") McpPickerListItem(assistant, listOf(server), requireNotNull(manager),
                            Modifier.semantics { contentDescription = "mcp-fixture-entry" }) {
                            assistant = it
                            record.writeText("{\"selected\":${server.id in it.mcpServers}}")
                        }
                        else Text("Image options fixture")
                    }
                    if (mode != "mcp" && visible) ImageGenerationSettingsBottomSheet(
                        state, constraints, { state = it.constrained(constraints)
                            record.writeText("{\"resolution\":\"${state.resolution}\",\"background\":\"${state.background}\"}") },
                        if (native) model.modelId else null,
                        if (native) ProviderRequestChannel.GOOGLE_AI_STUDIO else null, 0,
                        rememberBottomSheetState(initialValue = SheetValue.Hidden,
                            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)), { visible = false },
                    )
                }
            }
        }
    }
}
