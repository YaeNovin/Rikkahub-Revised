package me.rerere.ai.provider

import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSearchSupportTest {
    @Test
    fun `native discovery requires first-party provider protocol and supported model`() {
        val gpt54 = Model(modelId = "gpt-5.4")
        assertTrue(supportsNativeToolSearch(
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = true), gpt54,
        ))
        assertFalse(supportsNativeToolSearch(
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = false), gpt54,
        ))
        assertFalse(supportsNativeToolSearch(
            ProviderSetting.OpenAI(baseUrl = "https://relay.example/v1", useResponseApi = true), gpt54,
        ))
        assertFalse(supportsNativeToolSearch(
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = true),
            Model(modelId = "gpt-5.3"),
        ))
        assertTrue(supportsNativeToolSearch(
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1"), Model(modelId = "gpt-6.3-astra"),
        ))

        val claude45 = Model(modelId = "claude-sonnet-4-5-20250929")
        assertTrue(supportsNativeToolSearch(
            ProviderSetting.Claude(baseUrl = "https://api.anthropic.com/v1"), claude45,
        ))
        assertFalse(supportsNativeToolSearch(
            ProviderSetting.Claude(baseUrl = "https://gateway.example/v1"), claude45,
        ))
        assertFalse(supportsNativeToolSearch(
            ProviderSetting.Claude(baseUrl = "https://api.anthropic.com/v1"), Model(modelId = "claude-sonnet-4-4"),
        ))
        assertFalse(supportsNativeToolSearch(ProviderSetting.Google(), Model(modelId = "gemini-4-flash")))
    }

    @Test
    fun `deferred tools remain runtime only and keep discovery plus tts eager`() {
        val tools = listOf(
            tool("get_session_capabilities"),
            tool("get_text_capabilities"),
            tool("get_other_capabilities"),
            tool("text_to_speech"),
            tool("workspace_execute"),
        )
        val loaded = tools.forNativeToolSearch(enabled = true)
        assertEquals(listOf(false, false, false, false, true), loaded.map { it.deferLoading })
        assertTrue(tools.forNativeToolSearch(enabled = false).none { it.deferLoading })
    }

    private fun tool(name: String) = Tool(name = name, description = name, execute = { emptyList<UIMessagePart>() })
}
