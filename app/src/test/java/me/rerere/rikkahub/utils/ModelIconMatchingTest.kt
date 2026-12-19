package me.rerere.rikkahub.utils

import me.rerere.ai.provider.Model
import org.junit.Assert.*
import org.junit.Test

class ModelIconMatchingTest {
    @Test fun `icons use recognized model names and keep ID fallback for nicknames`() {
        assertEquals("gemini-color.svg", computeAIIcon(Model(modelId = "deployment-42", displayName = "Google Gemini 4 Argon")))
        assertEquals("openai.svg", computeAIIcon(Model(modelId = "deployment", displayName = "GPT 6.1 Sol")))
        assertEquals("deepseek-color.svg", computeAIIcon(Model(modelId = "gpt-4o", displayName = "DeepSeek V4 Pro")))
        assertEquals("openai.svg", computeAIIcon(Model(modelId = "gpt-4o", displayName = "我的助手")))
        assertNull(computeAIIcon(Model(modelId = "opaque", displayName = "未命名助手")))
    }

    @Test fun `new vendor names and Chinese aliases use model logos before provider prefixes`() {
        val examples = mapOf(
            "Gemini 4 Neon" to "gemini-color.svg", "Google Claude Haiku 5.5" to "claude-color.svg",
            "MiniMax M4" to "minimax-color.svg", "稀宇 海螺" to "minimax-color.svg",
            "通义千问 4 Max" to "qwen-color.svg", "千问4 Max" to "qwen-color.svg",
            "腾讯混元 Hy4" to "hunyuan-color.svg", "hy4-flash" to "hunyuan-color.svg",
            "tencent/hy3" to "hunyuan-color.svg", "腾讯 TokenHub" to "tencent-color.svg",
            "Tencent MiniMax M4" to "minimax-color.svg", "可灵 AI" to "kling-color.svg",
            "kling-v1-6" to "kling-color.svg", "百灵 Ling 2" to "ling.png",
            "阿里云百炼" to "bailian-color.svg", "Alibaba Model Studio" to "bailian-color.svg",
            "DashScope" to "bailian-color.svg", "通義千問" to "qwen-color.svg", "通义" to "qwen-color.svg",
            "阿里云百炼 Qwen4 Max" to "qwen-color.svg", "Hy-MT3-Pro" to "hunyuan-color.svg",
            "subq-savant-1.4" to "subq-color.svg", "SUBQ SAVANT LATEST" to "subq-color.svg",
            "subquadratic/subq-savant-1.4" to "subq-color.svg", "Subquadratic" to "subq-color.svg",
            "agnes-3-flash" to "agnes.svg", "Agnes 3.0 Flash" to "agnes.svg",
            "Agnes/agnes-2.5-pro-theta" to "agnes.svg", "OpenAI Agnes 3.0 Pro" to "agnes.svg",
        )
        examples.forEach { (name, icon) -> assertEquals(name, icon, computeAIIconByName(name)) }
    }

    @Test fun `ordinary words do not accidentally select a provider logo`() {
        for (name in listOf("foo2", "string", "spring", "back3", "stepfather", "automatic", "clothing", "example", "subquery", "subquadratician"))
            assertNull(name, computeAIIconByName(name))
    }
}
