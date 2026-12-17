package me.rerere.ai.registry

import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.normalizeCompactVendorModelId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRegistryTest {
    @Test
    fun testGPT5() {
        assertTrue(ModelRegistry.GPT_5.match("gpt-5"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-5-chat"))
        assertTrue(ModelRegistry.GPT_5.match("gpt-5-mini"))
        assertFalse(ModelRegistry.GPT_5.match("deepseek-v3"))
        assertFalse(ModelRegistry.GPT_5.match("gemini-2.0-flash"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-5.1"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-4o"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-5.0"))
        assertFalse(ModelRegistry.GPT_5.match("gpt-6"))
    }

    @Test
    fun testCompactVendorIdsRetainReasoningCapabilities() {
        val reasoning = listOf(ModelAbility.TOOL, ModelAbility.REASONING)
        assertEquals("gpt-5-4", "GPT54".normalizeCompactVendorModelId())
        assertEquals("gpt-6-astra", "GPT6Astra".normalizeCompactVendorModelId())
        assertEquals("gemini-3-8-flash", "Gemini38Flash".normalizeCompactVendorModelId())
        assertEquals("qwen3-8flash", "Qwen38Flash".normalizeCompactVendorModelId())
        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("GPT54"))
        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("Gemini35-Flash"))
        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("Claude46-Sonnet"))
        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("Qwen38-Max"))
        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("DeepSeekR1"))
    }

    @Test
    fun testGpt6AstraAliasesAndQwen38Modalities() {
        val reasoning = listOf(ModelAbility.TOOL, ModelAbility.REASONING)
        val vision = listOf(Modality.TEXT, Modality.IMAGE)

        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("gpt-6-astra"))
        assertEquals(reasoning, ModelRegistry.MODEL_ABILITIES.getData("ChatGPT 6-Astra"))
        assertEquals(vision, ModelRegistry.MODEL_INPUT_MODALITIES.getData("gpt-6-astra"))
        assertEquals(vision, ModelRegistry.MODEL_INPUT_MODALITIES.getData("qwen3.8-flash"))
        assertEquals(vision, ModelRegistry.MODEL_INPUT_MODALITIES.getData("qwen3.8-max-0902"))
    }

    @Test
    fun testGpt63AstraAndSubQSavantModalities() {
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE, Modality.AUDIO),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("gpt-6.3-astra"),
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("GPT63Astra"),
        )
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("subq-savant-1.4"),
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("subq-savant-1.4"),
        )
    }

    @Test
    fun testGemini25() {
        assertTrue(ModelRegistry.GEMINI_LATEST.match("gemini-flash-latest"))
        assertTrue(ModelRegistry.GEMINI_LATEST.match("gemini-pro-latest"))
        assertTrue(ModelRegistry.GEMINI_2_5_FLASH.match("gemini-2.5-flash"))
        assertFalse(ModelRegistry.GEMINI_2_5_FLASH.match("gemini-2.5-pro"))
        assertFalse(ModelRegistry.GEMINI_2_5_FLASH.match("gemini-2.5-flash-image-preview"))
        assertTrue(ModelRegistry.GEMINI_2_5_IMAGE.match("gemini-2.5-flash-image"))
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_OUTPUT_MODALITIES.getData("gemini-2.5-flash-image")
        )
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_OUTPUT_MODALITIES.getData("gemini-2.5-flash")
        )
    }

    @Test
    fun testGemini3Series() {
        assertTrue(ModelRegistry.GEMINI_3_SERIES.match("gemini-3-pro-preview"))
        assertTrue(ModelRegistry.GEMINI_3_SERIES.match("gemini-3.1-flash-image-preview"))
        assertTrue(ModelRegistry.GEMINI_3_7_FLASH.match("gemini-3.7-flash"))
        assertTrue(ModelRegistry.GEMINI_3_8_FLASH.match("gemini-3.8-flash"))
        assertTrue(ModelRegistry.GEMINI_3_SERIES.match("vendor/gemini-3.7-flash"))
        assertTrue(ModelRegistry.GEMINI_3_SERIES.match("vendor/gemini-3.8-flash"))
        assertTrue(ModelRegistry.GEMINI_3_SERIES.match("vendor/gemini-3.5-flash"))
        assertFalse(ModelRegistry.GEMINI_3_SERIES.match("gemini-2.5-pro"))
    }

    @Test
    fun testImageModelTypes() {
        assertEquals(ModelType.IMAGE, ModelRegistry.MODEL_TYPE.getData("gemini-3-pro-image-preview"))
        assertEquals(ModelType.IMAGE, ModelRegistry.MODEL_TYPE.getData("gemini-3.1-flash-image-preview"))
        assertEquals(ModelType.IMAGE, ModelRegistry.MODEL_TYPE.getData("gpt-image-2"))
        assertEquals(ModelType.EMBEDDING, ModelRegistry.MODEL_TYPE.getData("BAAI/bge-m3"))
        assertEquals(ModelType.IMAGE, ModelRegistry.MODEL_TYPE.getData("doubao-seedream-5-0-lite"))
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("doubao-seedream-5-0-lite")
        )
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_OUTPUT_MODALITIES.getData("doubao-seedream-5-0-lite")
        )
    }

    @Test
    fun testClaudeSeries() {
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-sonnet-4-6"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-opus-4-6"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-opus-4-7"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-opus-4-8"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-sonnet-5"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-opus-5"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-fable-5"))
        assertFalse(ModelRegistry.CLAUDE_SERIES.match("claude-sonnet-4-5-20250929"))
        assertFalse(ModelRegistry.CLAUDE_SERIES.match("claude-opus-4-5-20251101"))
        assertFalse(ModelRegistry.CLAUDE_SERIES.match("claude-haiku-4-5-20251001"))
        assertFalse(ModelRegistry.CLAUDE_SERIES.match("claude-3-7-sonnet-20250219"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-mythos-5"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-mythos-5-2"))
        assertTrue(ModelRegistry.CLAUDE_SERIES.match("claude-mythos-preview"))
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("claude-mythos-5-2")
        )
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("claude-sonnet-5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("claude-opus-5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("claude-fable-5")
        )
    }

    @Test
    fun testSpecificityPriority() {
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("kimi-k2.5")
        )
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("kimi-k2")
        )
    }

    @Test
    fun testOpenAIOModels() {
        assertTrue(ModelRegistry.OPENAI_O_MODELS.match("o1"))
        assertTrue(ModelRegistry.OPENAI_O_MODELS.match("o3-mini"))
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("o3-mini")
        )
    }

    @Test
    fun testGlm5AndMinimaxM25() {
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("glm-5")
        )
        assertEquals(
            listOf(Modality.TEXT),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("minimax-m2.5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("glm-5")
        )
        assertEquals(
            listOf(ModelAbility.TOOL, ModelAbility.REASONING),
            ModelRegistry.MODEL_ABILITIES.getData("minimax-m2.5")
        )
    }

    @Test
    fun testMuseSparkAndGlimmer() {
        val visionInput = listOf(Modality.TEXT, Modality.IMAGE)
        val toolReasoning = listOf(ModelAbility.TOOL, ModelAbility.REASONING)
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-spark"))
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-spark-1.2"))
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-glimmer"))
        assertEquals(visionInput, ModelRegistry.MODEL_INPUT_MODALITIES.getData("muse-glimmer-30b"))
        assertEquals(toolReasoning, ModelRegistry.MODEL_ABILITIES.getData("muse-spark"))
        assertEquals(toolReasoning, ModelRegistry.MODEL_ABILITIES.getData("muse-glimmer-30b"))
    }

    @Test
    fun testDeepseekV4() {
        val reasonerAbilities = ModelRegistry.MODEL_ABILITIES.getData("deepseek-reasoner")
        assertEquals(
            reasonerAbilities,
            ModelRegistry.MODEL_ABILITIES.getData("deepseek-v4-flash")
        )
        assertEquals(
            reasonerAbilities,
            ModelRegistry.MODEL_ABILITIES.getData("deepseek-v4-pro")
        )
        assertEquals(
            reasonerAbilities,
            ModelRegistry.MODEL_ABILITIES.getData("deepseek-v4.1-flash")
        )
        assertEquals(
            listOf(Modality.TEXT, Modality.IMAGE),
            ModelRegistry.MODEL_INPUT_MODALITIES.getData("deepseek-flash")
        )
    }
}
