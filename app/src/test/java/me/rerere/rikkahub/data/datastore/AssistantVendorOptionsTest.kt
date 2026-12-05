package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import me.rerere.ai.provider.*
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.ui.pages.assistant.detail.*
import org.junit.Assert.*
import org.junit.Test

class AssistantVendorOptionsTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun `assistant stores vendor options and old backups get harmless defaults`() {
        val original = Assistant(
            hunyuanOptions = HunyuanGenerationOptions(preservedThinking = HunyuanToggle.DISABLED, responseFormat = HunyuanResponseFormat.JSON_OBJECT),
            miniMaxOptions = MiniMaxGenerationOptions(mediaDetail = MiniMaxMediaDetail.HIGH, videoFps = .5f, maxLongSidePixel = 1288),
            claudeOptions = ClaudeGenerationOptions(speed = ClaudeSpeed.FAST, prefixMismatch = ClaudePrefixMismatch.DROP_BLOCK, thinkingMode = ClaudeThinkingMode.BETWEEN_TOOLS),
            geminiOptions = GeminiGenerationOptions(allowedFunctionNames = listOf("lookup")),
            deepSeekOptions = DeepSeekGenerationOptions(experimentalMode = DeepSeekExperimentalMode.FIM,
                strictToolCalls = true, assistantPrefix = "Answer:", reasoningPrefix = "Plan:", fimSuffix = "suffix", fimLogProbs = 4),
        )
        val restored = json.decodeFromString<Assistant>(json.encodeToString(original))
        assertEquals(original.hunyuanOptions, restored.hunyuanOptions)
        assertEquals(original.miniMaxOptions, restored.miniMaxOptions)
        assertEquals(original.claudeOptions, restored.claudeOptions)
        assertEquals(original.geminiOptions, restored.geminiOptions)
        assertEquals(original.deepSeekOptions, restored.deepSeekOptions)
        val old = json.decodeFromString<Assistant>("{}")
        assertEquals(HunyuanToggle.DEFAULT, old.hunyuanOptions.preservedThinking)
        assertEquals(ClaudeSpeed.DEFAULT, old.claudeOptions.speed)
        assertTrue(old.geminiOptions.allowedFunctionNames.isEmpty())
        assertNull(old.miniMaxOptions.videoFps)
        assertEquals(DeepSeekExperimentalMode.CHAT, old.deepSeekOptions.experimentalMode)
        assertFalse(old.deepSeekOptions.strictToolCalls)
    }

    @Test fun `Hunyuan has its own parameter family and endpoint while keeping the selected wire protocol`() {
        val model = Model(modelId = "deployment", displayName = "混元 Hy4")
        for (provider in listOf(ProviderSetting.OpenAI(baseUrl = "https://tokenhub.tencentmaas.com/v1"),
            ProviderSetting.Claude(baseUrl = "https://tokenhub-intl.tencentcloudmaas.com/v1"))) {
            assertEquals(ModelParameterFamily.HUNYUAN, model.resolveParameterFamily(provider))
            assertEquals(ParameterEndpoint.HUNYUAN, provider.parameterRequestRoute().endpoint)
        }
        assertEquals(ParameterWireProtocol.OPENAI_RESPONSES,
            ProviderSetting.OpenAI(baseUrl = "https://tokenhub.tencentmaas.com/v1", useResponseApi = true).parameterRequestRoute().protocol)
        // The new TokenHub page must not replace existing generic controls for older Hunyuan APIs.
        assertEquals(ModelParameterFamily.OPENAI,
            Model(modelId = "hunyuan-turbos-latest").resolveParameterFamily(ProviderSetting.OpenAI()))
        assertEquals(ModelParameterFamily.CLAUDE,
            Model(modelId = "hunyuan-turbos-latest").resolveParameterFamily(ProviderSetting.Claude()))
    }
}
