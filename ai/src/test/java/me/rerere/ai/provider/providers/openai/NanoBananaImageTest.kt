package me.rerere.ai.provider.providers.openai

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.provider.providers.google.buildGoogleImageRequestBody
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class NanoBananaImageTest {
    private val supplier = ProviderSetting.OpenAI(baseUrl = "https://api.lk888.ai/v1", apiKey = "fixture")
    private val provider = OpenAIProvider(OkHttpClient())
    private fun constraints(id: String) = provider.imageGenerationConstraints(supplier, Model(modelId = id))

    @Test fun `official and supplier aliases detect images without matching unrelated models`() {
        for (id in listOf("gemini-nano-banana-3", "gemini-nano-banana-2.1", "banana-3", "banana-2.1-token")) {
            val model = Model(modelId = id).withDetectedCapabilities()
            assertEquals(id, ModelType.IMAGE, model.type)
            assertEquals(id, 131072, model.contextWindowTokens)
            assertTrue(id, Modality.IMAGE in model.outputModalities)
        }
        for (id in listOf("banana-30", "banana-2.10", "banana-other")) assertNull(nanoBananaVersion(id))
    }

    @Test fun `automatic media routing is supplier scoped and respects overrides`() {
        val model = Model(modelId = "banana-3")
        assertEquals("/media/generate", supplier.imageApiPath(model))
        assertEquals("/media/generate", supplier.imageApiPath(model, edit = true))
        assertEquals("/images/generations", ProviderSetting.OpenAI().imageApiPath(model))
        assertEquals("/images/generations", supplier.imageApiPath(model.copy(imageGenerationPath = "/images/generations")))
        assertEquals("/media/status", lingkeImageStatusPath(model))
        assertEquals("/skills/task-status", lingkeImageStatusPath(Model(modelId = "tt-image-2.6")))
    }

    @Test fun `capabilities separate native Google from supplier media restrictions`() {
        val google = GoogleProvider(OkHttpClient())
        val v3 = google.imageGenerationConstraints(ProviderSetting.Google(), Model(modelId = "gemini-nano-banana-3"))
        assertEquals(setOf("1K", "2K", "4K", "8K"), v3.supportedResolutionValues)
        assertEquals(setOf("minimal", "medium", "high"), v3.supportedThinkingValues)
        assertTrue(v3.supportsImageSearchGrounding)
        val media3 = constraints("banana-3")
        assertEquals(v3.supportedSizes, media3.supportedSizes)
        assertEquals(v3.supportedBackgroundValues, media3.supportedBackgroundValues)
        assertEquals(14, media3.maxReferenceImages)
        assertFalse(media3.supportsImageSearchGrounding)
        val media21 = constraints("banana-2.1")
        assertFalse("8K" in media21.supportedResolutionValues)
        assertTrue(media21.supportedBackgroundValues.isEmpty())
        assertEquals(setOf("minimal", "high"), media21.supportedThinkingValues)
    }

    @Test fun `Banana media request maps UI parameters without GPT fields or model rewrite`() {
        val params = ImageGenerationParams(Model(modelId = "banana-3-token"), "fixture", size = "1:8",
            resolution = "8K", thinkingLevel = "medium", background = "TRANSPARENT",
            quality = "high", outputFormat = "webp", geminiOptions = GeminiImageGenerationOptions(webSearchGrounding = true),
            customBody = listOf(CustomBody("params", buildJsonObject {
                put("version", "sunburst"); put("model", "wrong"); put("notify_url", "https://notify.test")
            })))
        val body = buildLingkeImageRequest(params, constraints = constraints(params.model.modelId))
        assertEquals("banana-3-token", body.getValue("model").jsonPrimitive.content)
        assertEquals("https://notify.test", body.getValue("notify_url").jsonPrimitive.content)
        val options = body.getValue("params").jsonObject
        assertEquals(setOf("n", "aspectRatio", "imageSize", "thinkingLevel", "background", "web_search"), options.keys)
        assertEquals("8K", options.getValue("imageSize").jsonPrimitive.content)
        assertEquals("TRANSPARENT", options.getValue("background").jsonPrimitive.content)
        assertTrue(options.getValue("web_search").jsonPrimitive.boolean)
    }

    @Test fun `unsupported resolutions and thinking are rejected before paid transport`() {
        for (params in listOf(
            ImageGenerationParams(Model(modelId = "banana-2.1"), "fixture", resolution = "8K"),
            ImageGenerationParams(Model(modelId = "banana-2.1"), "fixture", thinkingLevel = "medium"),
            ImageGenerationParams(Model(modelId = "banana-3"), "fixture", size = "123x456"),
            ImageGenerationParams(Model(modelId = "banana-3"), "fixture", numOfImages = 2),
        )) assertTrue(runCatching { buildLingkeImageRequest(params, constraints = constraints(params.model.modelId)) }.isFailure)
    }

    @Test fun `native Google sends image config background with exact official schema`() {
        val constraints = GoogleProvider(OkHttpClient()).imageGenerationConstraints(ProviderSetting.Google(), Model(modelId = "gemini-nano-banana-3"))
        val body = buildGoogleImageRequestBody("fixture", "4:1", "8K", thinkingLevel = "medium",
            background = "TRANSPARENT", customBody = emptyList(), constraints = constraints, imageParts = emptyList())
        val config = body.getValue("generationConfig").jsonObject
        assertEquals("TRANSPARENT", config.getValue("imageConfig").jsonObject.getValue("background").jsonPrimitive.content)
        assertEquals("medium", config.getValue("thinkingConfig").jsonObject.getValue("thinkingLevel").jsonPrimitive.content)
    }

    @Test fun `media edit forwards thinking search references and polls the documented status endpoint`() = runBlocking {
        val paths = mutableListOf<String>()
        val file = File.createTempFile("banana-ref", ".png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); paths += request.url.encodedPath
            val result = when (request.url.encodedPath) {
                "/v1/media/generate" -> {
                    val b = okio.Buffer(); request.body!!.writeTo(b)
                    val options = Json.parseToJsonElement(b.readUtf8()).jsonObject.getValue("params").jsonObject
                    assertEquals("high", options.getValue("thinkingLevel").jsonPrimitive.content)
                    assertTrue(options.getValue("web_search").jsonPrimitive.boolean)
                    assertEquals("data:image/png;base64,AQID", options.getValue("images").jsonArray.single().jsonPrimitive.content)
                    """{"code":200,"data":{"task_id":"fixture"}}"""
                }
                "/v1/media/status" -> """{"state":"success","is_final":true,"result_url":"https://cdn.test/result.png"}"""
                else -> { assertNull(request.header("Authorization")); "image bytes" }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(result.toResponseBody()).build()
        }.build()
        try {
            val output = OpenAIProvider(client).editImage(supplier, ImageEditParams(Model(modelId = "banana-3"), "fixture",
                listOf(file.path), thinkingLevel = "high", geminiOptions = GeminiImageGenerationOptions(webSearchGrounding = true))).toList()
            output.forEach { it.temporaryFilePath?.let(::File)?.delete() }
            assertEquals(listOf("/v1/media/generate", "/v1/media/status", "/result.png"), paths)
        } finally { file.delete() }
    }
}
