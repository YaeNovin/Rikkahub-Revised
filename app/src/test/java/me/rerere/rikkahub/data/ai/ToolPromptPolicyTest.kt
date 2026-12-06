package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.tools.local.createTextToSpeechTool
import me.rerere.tts.provider.TTSProviderSetting
import me.rerere.tts.provider.speechToolGuidance
import org.junit.Assert.*
import org.junit.Test

class ToolPromptPolicyTest {
    @Test fun `only TTS guidance is evaluated and its complete model contract survives`() {
        val provider = TTSProviderSetting.MiniMax(model = "speech-2.8-turbo")
        val speech = createTextToSpeechTool(provider, { provider }) { _, _ -> error("No playback") }
        val other = listOf("list_renderers", "generate_creative_text", "use_skill", "mcp__test__query").map { name ->
            Tool(name, "fixture", systemPrompt = { _, _ -> error("No automatic catalog evaluation: $name") },
                execute = { error("No execution") })
        }
        assertEquals(provider.speechToolGuidance(), automaticToolGuidance(other + speech, Model(), emptyList()))
        assertEquals("", automaticToolGuidance(other, Model(), listOf(UIMessage.user("hello"))))
    }
}
