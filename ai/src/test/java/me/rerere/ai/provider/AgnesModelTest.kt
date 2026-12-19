package me.rerere.ai.provider

import kotlinx.serialization.json.*
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.registry.ModelRegistry
import org.junit.Assert.*
import org.junit.Test

class AgnesModelTest {
    @Test fun `official ids and compatible aliases retain their wire id`() {
        for (id in listOf("agnes-3-flash", "agnes-3.0-flash", "Agnes/agnes-3.0-pro", "agnes-2.5-pro", "agnes-2.5-pro-beta", "agnes-2.5-pro-theta")) {
            val model = Model(modelId = id).withDetectedCapabilities()
            assertEquals(id, model.modelId)
            assertEquals(ModelParameterFamily.AGNES, model.inferParameterFamily())
            assertTrue(id, model.supportsReasoningCapability())
            assertTrue(id, model.supportsFunctionCalling())
            assertTrue(id, Modality.IMAGE in model.inputModalities)
            assertFalse(id, Modality.AUDIO in model.inputModalities)
        }
        val opaque = Model(modelId = "deployment-42", displayName = "Agnes 3.0 Flash").withDetectedCapabilities()
        assertEquals(ModelParameterFamily.AGNES, opaque.inferParameterFamily())
        assertEquals("deployment-42", opaque.modelId)
        assertEquals(512_000, opaque.contextWindowTokens)
    }

    @Test fun `unrelated and non chat names never inherit text parameters`() {
        for (id in listOf("magnesium", "agnes-image-2.5-flash", "agnes-video-2.5", "agnes-sys1-1.0", "agnes-2.5-pro-alpha", "agnes-4-pro"))
            assertNull(id, resolveAgnesModelSpec(id))
    }

    @Test fun `metadata wins and context limits apply on each discovery protocol`() {
        for (protocol in ModelDiscoveryProtocol.entries) {
            assertEquals(512_000, buildJsonObject { }.contextWindowTokensOrNull("agnes-3-flash", protocol))
            assertEquals(123456, buildJsonObject { put("context_length", 123456) }.contextWindowTokensOrNull("agnes-3.0-flash", protocol))
        }
        assertEquals(1_000_000, inferContextWindowTokens("agnes-3.0-pro"))
        assertEquals(1_000_000, inferContextWindowTokens("agnes-2.5-pro-beta"))
    }

    @Test fun `thinking levels and media are protocol scoped`() {
        val model = Model(modelId = "agnes-3.0-flash")
        val chat = ProviderSetting.OpenAI(baseUrl = "https://apihub.agnes-ai.com/v1")
        val responses = chat.copy(useResponseApi = true)
        assertEquals(listOf(ReasoningLevel.OFF, ReasoningLevel.AUTO, ReasoningLevel.HIGH), resolveReasoningLevelSupport(model, chat).levels)
        assertEquals(listOf(ReasoningLevel.AUTO), resolveReasoningLevelSupport(model, responses).levels)
        assertTrue(resolveMediaInputSupport(model, chat).video)
        assertFalse(resolveMediaInputSupport(model, chat).audio)
        assertFalse(resolveMediaInputSupport(model, responses).video)
        assertFalse(resolveMediaInputSupport(Model(modelId = "agnes-2.5-pro"), chat).video)
        assertFalse(resolveMediaInputSupport(model, ProviderSetting.Claude()).video)
    }

    @Test fun `protocol normalization bounds output and excludes other vendor thinking fields`() {
        val params = TextGenerationParams(model = Model(modelId = "agnes-3.0-flash"), reasoningLevel = ReasoningLevel.HIGH)
        val body = buildJsonObject {
            put("max_tokens", 999999)
            put("reasoning_effort", "high")
            put("chat_template_kwargs", buildJsonObject { put("other", "keep") })
        }.withAgnesRequestOptions(params, "chat")
        assertEquals(65536, body["max_tokens"]?.jsonPrimitive?.int)
        assertFalse(body.containsKey("reasoning_effort"))
        assertTrue(body["chat_template_kwargs"]!!.jsonObject["enable_thinking"]!!.jsonPrimitive.boolean)
        assertEquals("keep", body["chat_template_kwargs"]!!.jsonObject["other"]!!.jsonPrimitive.content)
        val messages = buildJsonObject { put("max_tokens", 1500) }.withAgnesRequestOptions(params, "messages")
        assertEquals(1499, messages["thinking"]!!.jsonObject["budget_tokens"]!!.jsonPrimitive.int)
        val small = buildJsonObject { put("max_tokens", 10) }.withAgnesRequestOptions(params, "messages")
        assertEquals("disabled", small["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }
}
