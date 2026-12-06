package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.provider.providers.openai.OpenAIProvider
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.model.ImageGenerationRequestState
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

/** Uses the real provider adapters consumed by the image page; never sends network requests. */
class ChatImageModelParametersTest {
    private val client = OkHttpClient()
    private val openAI = OpenAIProvider(client)
    private val google = GoogleProvider(client)
    private val setting = ProviderSetting.OpenAI()

    private fun enum(schema: JsonElement) = schema.jsonObject.getValue("enum").jsonArray.map { it.jsonPrimitive.content }.toSet()
    private fun contract(model: Model, constraints: ImageGenerationConstraints, provider: ProviderSetting = setting) =
        ChatImageParameters(model, constraints.forChatImageTool(), imageConfigurationId(provider, model, constraints.forChatImageTool()))

    @Test fun `adapted OpenAI protocol families expose only their exact fixed presets and supported resolutions`() {
        val families = listOf("gpt-image-1", "gpt-image-1-mini", "gpt-image-1.5", "gpt-image-2",
            "gpt-image-2.5-flare", "gpt-image-2.5-sunburst", "gpt-image-2.6-flare", "gpt-image-2.6-sunburst",
            "dall-e-2", "dall-e-3", "seedream-4.0", "seedream-5.0-lite", "qwen-image", "qwen-image-3",
            "flux.1-dev", "stable-diffusion-xl", "hunyuan-image-3.0", "grok-imagine-image", "grok-imagine-image-2.0")
        for (id in families) {
            val model = Model(modelId = id, type = ModelType.IMAGE)
            val constraints = openAI.imageGenerationConstraints(setting, model)
            val schema = contract(model, constraints).schema().properties
            val geometry = if (constraints.sizeRequestField == "aspect_ratio") "aspect_ratio" else "size"
            if (constraints.supportedSizes.isNullOrEmpty()) assertFalse(id, geometry in schema)
            else assertEquals(id, constraints.supportedSizes, enum(schema.getValue(geometry)))
            if (constraints.supportedResolutionValues.isEmpty()) assertFalse(id, "resolution" in schema)
            else assertEquals(id, constraints.supportedResolutionValues, enum(schema.getValue("resolution")))
            // Reference-image editing is a different operation from this text-to-image tool.
            assertFalse(id, "input_fidelity" in schema)
            assertFalse(id, schema.toString().contains("Custom size"))
        }
    }

    @Test fun `Google image families retain their own aspect resolution and thinking choices`() {
        val provider = ProviderSetting.Google()
        for (id in listOf("gemini-2.5-flash-image", "gemini-3-pro-image", "gemini-3.1-flash-image",
            "gemini-3.1-flash-lite-image", "gemini-nano-banana-2.1")) {
            val model = Model(modelId = id, type = ModelType.IMAGE)
            val constraints = google.imageGenerationConstraints(provider, model)
            val schema = contract(model, constraints, provider).schema().properties
            assertTrue(id, constraints.supportsGeneration)
            assertEquals(id, constraints.supportedSizes, enum(schema.getValue("aspect_ratio")))
            assertFalse(id, "size" in schema)
            if (constraints.supportedResolutionValues.isNotEmpty())
                assertEquals(id, constraints.supportedResolutionValues, enum(schema.getValue("resolution")))
            else assertFalse(id, "resolution" in schema)
            if (constraints.supportedThinkingValues.isNotEmpty())
                assertEquals(id, constraints.supportedThinkingValues, enum(schema.getValue("thinking_level")))
            assertTrue(id, "include_text_response" in schema && "safety_settings" in schema)
            assertEquals(id, constraints.supportsImageSearchGrounding, "image_search_grounding" in schema)
        }
    }

    @Test fun `configured deployment names use matching native parameters and preserve media transport restrictions`() = runBlocking {
        val model = Model(modelId = "my-deployment", displayName = "GPT Image 2.6", type = ModelType.IMAGE,
            imageGenerationPath = "/v1/media/generate")
        val provider = setting.copy(baseUrl = "https://proxy.invalid/v1")
        val constraints = openAI.imageGenerationConstraints(provider, model)
        val contract = contract(model, constraints, provider)
        val properties = contract.schema().properties
        assertFalse("count" in properties)
        assertEquals(setOf("flare", "sunburst"), enum(properties.getValue("version")))
        assertTrue(setOf("quality", "output_format", "background", "output_compression", "complexity").all { it in properties })
        assertEquals(constraints.supportedSizes, enum(properties.getValue("size")))
        val result = Json.parseToJsonElement((contract.queryTool().execute(buildJsonObject {
            put("output_format", "gif"); put("parameter", "size")
        }).single() as UIMessagePart.Text).text).jsonObject
        assertEquals(setOf("auto", "512x512"), enum(result["parameters"]!!.jsonObject.getValue("size")))
    }

    @Test fun `GPT image preset selection rejects a provider-valid unlisted dimension`() {
        val model = Model(modelId = "gpt-image-2.6", type = ModelType.IMAGE)
        val constraints = openAI.imageGenerationConstraints(setting, model)
        val contract = contract(model, constraints)
        val preset = "1536x1024"
        fun input(size: String) = buildJsonObject {
            put("prompt", "watercolor lighthouse"); put("configuration_id", contract.configurationId); put("size", size)
        }
        assertEquals(preset, contract.options(input(preset), ImageGenerationRequestState()).size)
        assertTrue(validImageToolSize("1200x1200", constraints))
        assertTrue(runCatching { contract.options(input("1200x1200"), ImageGenerationRequestState()) }.isFailure)
    }
}
