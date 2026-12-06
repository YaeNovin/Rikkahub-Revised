package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import me.rerere.ai.provider.*
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.*
import me.rerere.rikkahub.data.model.ImageGenerationRequestState
import me.rerere.rikkahub.data.model.toParams
import org.junit.Assert.*
import org.junit.Test

class ChatImageParametersTest {
    @Test fun `wire declarations expose only parameters explicitly discovered in this user turn`() = runBlocking {
        val access = ImageParameterAccess()
        val lazy = ChatImageParameters(model, pixel, "configuration", access)
        assertEquals(setOf("prompt", "configuration_id", "wait_for_completion", "allow_background_completion"), lazy.schema().properties.keys)
        lazy.queryTool().execute(buildJsonObject {})
        assertFalse("count" in lazy.schema().properties)
        val args = buildJsonObject { put("parameter", "count") }
        val output = lazy.queryTool().execute(args)
        assertTrue("count" in lazy.schema().properties)
        assertFalse("quality" in lazy.schema().properties || "size" in lazy.schema().properties)
        val user = me.rerere.ai.ui.UIMessage.user("Generate a picture")
        val result = me.rerere.ai.ui.UIMessage.assistant("").copy(parts = listOf(UIMessagePart.Tool("query", IMAGE_PARAMETERS_TOOL_NAME, args.toString(), output)))
        val restored = ImageParameterAccess(listOf(user, result))
        assertTrue("count" in ChatImageParameters(model, pixel, "configuration", restored).schema().properties)
        assertFalse("count" in ChatImageParameters(model, pixel, "different-model-config", restored).schema().properties)
        val next = ImageParameterAccess(listOf(user, result, me.rerere.ai.ui.UIMessage.user("Another topic")))
        assertFalse("count" in ChatImageParameters(model, pixel, "configuration", next).schema().properties)
    }

    private val model = Model(modelId = "fixture-image", type = ModelType.IMAGE)
    private val pixel = ImageGenerationConstraints(true, false, false, maxOutputImages = 8,
        supportedSizes = setOf("auto", "1024x1024", "1536x1024"), customSizeMultiple = 16,
        customSizeMinPixels = 512L * 512, customSizeMaxPixels = 2048L * 2048,
        supportedQualityValues = setOf("low", "high"), supportedOutputFormats = setOf("png", "webp"),
        supportsOutputCompression = true, seedRange = 0L..1000, stepsRange = 1..50, guidanceScaleRange = 0f..10f)
    private val contract = ChatImageParameters(model, pixel, "configuration")
    private fun input(vararg values: Pair<String, JsonElement>) = buildJsonObject {
        put("prompt", "a blue bird"); put("configuration_id", "configuration"); values.forEach { (key, value) -> put(key, value) }
    }

    @Test fun `overrides use actual model constraints and preserve omitted defaults without changing global state`() {
        val defaults = ImageGenerationRequestState(size = "1024x1024", quality = "high", seed = 10, count = 2)
        val result = contract.options(input("size" to JsonPrimitive("1536x1024"), "count" to JsonPrimitive(6)), defaults)
        assertEquals(6, result.count); assertEquals("1536x1024", result.size)
        assertEquals("high", result.quality); assertEquals(10L, result.seed)
        assertEquals(2, defaults.count)
        assertEquals("1024x1024", contract.options(input("size" to JsonPrimitive("1024×1024")), defaults).size)
        val params = result.toParams(model)
        assertEquals(6, params.numOfImages); assertEquals("a blue bird", params.prompt); assertEquals("1536x1024", params.size)
    }

    @Test fun `native aspect ratio and resolution are exposed only for the matching image model`() {
        val native = ChatImageParameters(model, pixel.copy(sizeRequestField = "aspect_ratio", supportsCustomSize = false,
            supportedSizes = setOf("1:1", "16:9"), supportedResolutionValues = setOf("1K", "2K", "4K")), "configuration")
        assertTrue("aspect_ratio" in native.schema().properties && "size" !in native.schema().properties)
        assertFalse("resolution" in contract.schema().properties)
        val result = native.options(input("aspect_ratio" to JsonPrimitive("16:9"), "resolution" to JsonPrimitive("4K")), ImageGenerationRequestState())
        assertEquals("16:9", result.size); assertEquals("4K", result.resolution)
        assertEquals("16:9", result.toParams(model).size)
        for ((key, value) in listOf("aspect_ratio" to "17:10", "resolution" to "3K", "resolution" to "2048x2048")) {
            assertTrue(key, runCatching { native.options(input(key to JsonPrimitive(value)), ImageGenerationRequestState()) }.isFailure)
        }
    }

    @Test fun `pixel dimensions are presets only even when the provider accepts arbitrary dimensions`() = runBlocking {
        assertTrue(pixel.supportsCustomSize)
        assertTrue(validImageToolSize("1280x1024", pixel))
        assertTrue(runCatching { contract.options(input("size" to JsonPrimitive("1280x1024")), ImageGenerationRequestState()) }.isFailure)
        assertEquals(pixel.supportedSizes, contract.schema().properties.getValue("size").jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet())
        val query = (contract.queryTool().execute(buildJsonObject { put("parameter", "size") }).single() as UIMessagePart.Text).text
        assertFalse(query, listOf("Custom", "customSize", "multiple=", "max_dimension", "pixels=").any(query::contains))
        val manual = ImageGenerationRequestState(size = "1280x1024")
        assertEquals("1280x1024", contract.options(input(), manual).size)
        // The model's fixed choices do not change the manual image page's constraints.
        assertTrue(pixel.supportsCustomSize)
    }

    @Test fun `models without adapted fixed sizes do not reveal a dimension parameter`() = runBlocking {
        val unknown = ChatImageParameters(model, pixel.copy(supportedSizes = null, supportedResolutionValues = emptySet()), "configuration")
        assertFalse("size" in unknown.schema().properties || "aspect_ratio" in unknown.schema().properties || "resolution" in unknown.schema().properties)
        val index = (unknown.queryTool().execute(buildJsonObject {}).single() as UIMessagePart.Text).text
        assertFalse(index.contains("\"size\"") || index.contains("\"resolution\""))
        assertTrue(runCatching { unknown.queryTool().execute(buildJsonObject { put("parameter", "size") }) }.isFailure)
        for (key in listOf("size", "width", "height", "aspect_ratio", "resolution", "supportsCustomSize")) {
            assertTrue(key, runCatching { unknown.options(input(key to JsonPrimitive("1024x1024")), ImageGenerationRequestState()) }.isFailure)
        }
    }

    @Test fun `old parameter snapshots cannot restore permission to reveal unbounded dimensions`() = runBlocking {
        val payload = Json.parseToJsonElement((contract.queryTool().execute(buildJsonObject { put("parameter", "size") }).single() as UIMessagePart.Text).text).jsonObject
        val legacy = JsonObject(payload - "contract_version")
        val history = listOf(me.rerere.ai.ui.UIMessage.user("Generate"), me.rerere.ai.ui.UIMessage.assistant("").copy(parts = listOf(
            UIMessagePart.Tool("old", IMAGE_PARAMETERS_TOOL_NAME, "{}", listOf(UIMessagePart.Text(legacy.toString()))))))
        val restored = ChatImageParameters(model, pixel, "configuration", ImageParameterAccess(history))
        assertFalse("size" in restored.schema().properties)
    }

    @Test fun `parameter queries are indexes by default and retrieve only a requested group or field`() = runBlocking {
        suspend fun query(args: JsonObject) = Json.parseToJsonElement((contract.queryTool().execute(args).single() as UIMessagePart.Text).text).jsonObject
        val index = query(buildJsonObject {})
        assertTrue("groups" in index); assertFalse("parameters" in index)
        val group = query(buildJsonObject { put("group", "composition") })["parameters"]!!.jsonObject
        assertEquals(setOf("size", "count"), group.keys)
        val field = query(buildJsonObject { put("parameter", "count") })["parameters"]!!.jsonObject
        assertEquals(setOf("count"), field.keys)
        assertEquals(8, field["count"]!!.jsonObject["maximum"]!!.jsonPrimitive.int)
        assertTrue(runCatching { query(buildJsonObject { put("group", "composition"); put("parameter", "size") }) }.isFailure)
    }

    @Test fun `stale or missing configuration cannot apply model overrides and route hashes never disclose credentials`() = runBlocking {
        val args = input("count" to JsonPrimitive(2))
        assertTrue(runCatching { contract.options(JsonObject(args - "configuration_id"), ImageGenerationRequestState()) }.isFailure)
        assertTrue(runCatching { contract.options(JsonObject(args + ("configuration_id" to JsonPrimitive("old"))), ImageGenerationRequestState()) }.isFailure)
        assertEquals("a blue bird", contract.options(buildJsonObject { put("prompt", "a blue bird") }, ImageGenerationRequestState()).prompt)
        val provider = ProviderSetting.OpenAI(apiKey = "private-key-sentinel", baseUrl = "https://private.invalid")
        val id = imageConfigurationId(provider, model, pixel)
        val safe = ChatImageParameters(model, pixel, id).queryTool().execute(buildJsonObject {}).toString()
        assertFalse(safe.contains("private-key-sentinel") || safe.contains("private.invalid"))
        assertNotEquals(id, imageConfigurationId(provider.copy(apiKey = "changed"), model, pixel))
    }

    @Test fun `unsupported parameters invalid types ranges and dimensions fail before any paid request`() {
        for ((key, value) in listOf("model" to JsonPrimitive("other"), "provider_id" to JsonPrimitive("other"),
            "resolution" to JsonPrimitive("4K"), "count" to JsonPrimitive(9), "count" to JsonPrimitive("2"),
            "size" to JsonPrimitive("1025x1024"), "quality" to JsonPrimitive("unknown"), "seed" to JsonPrimitive(1001),
            "steps" to JsonPrimitive(0), "guidance_scale" to JsonPrimitive(11), "wait_for_completion" to JsonPrimitive("true"))) {
            assertTrue(key, runCatching { contract.options(input(key to value), ImageGenerationRequestState()) }.isFailure)
        }
    }

    @Test fun `model specific options and output format limits stay aligned`() = runBlocking {
        val gpt = ChatImageParameters(model, pixel.copy(supportsGptImage26Options = true,
            supportedGptImage26Versions = setOf("flare", "sunburst"), supportedOutputFormats = setOf("png", "gif", "svg")), "configuration")
        val gif = gpt.options(input("output_format" to JsonPrimitive("gif"), "size" to JsonPrimitive("512x512"),
            "frame_count" to JsonPrimitive(4), "frame_duration_ms" to JsonPrimitive(200), "version" to JsonPrimitive("sunburst")), ImageGenerationRequestState())
        assertEquals(4, gif.gptImage26Options.frameCount); assertEquals("sunburst", gif.gptImage26Options.version)
        assertTrue(runCatching { gpt.options(input("output_format" to JsonPrimitive("gif"), "size" to JsonPrimitive("1024x1024")), ImageGenerationRequestState()) }.isFailure)
        val fixedGif = Json.parseToJsonElement((gpt.queryTool().execute(buildJsonObject {
            put("output_format", "gif"); put("parameter", "size")
        }).single() as UIMessagePart.Text).text).jsonObject["parameters"]!!.jsonObject["size"]!!.jsonObject
        assertEquals(setOf("auto", "512x512"), fixedGif["enum"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertTrue(runCatching { gpt.options(input("output_format" to JsonPrimitive("svg"), "count" to JsonPrimitive(2)), ImageGenerationRequestState()) }.isFailure)
        assertTrue(runCatching { gpt.options(input("frame_count" to JsonPrimitive(4)), ImageGenerationRequestState()) }.isFailure)
        val schema = Json.parseToJsonElement((gpt.queryTool().execute(buildJsonObject {
            put("output_format", "svg"); put("parameter", "count")
        }).single() as UIMessagePart.Text).text).jsonObject["parameters"]!!.jsonObject["count"]!!.jsonObject
        assertEquals(1, schema["maximum"]!!.jsonPrimitive.int)
        assertFalse("complexity" in contract.schema().properties)
    }

    @Test fun `wait selection is validated independently and old request snapshots stay readable`() {
        assertEquals("a blue bird", contract.options(input("wait_for_completion" to JsonPrimitive(true)), ImageGenerationRequestState()).prompt)
        val legacy = me.rerere.rikkahub.utils.JsonInstant.decodeFromString<ChatImageToolRequest>("""{"modelId":"m","providerId":"p","modelName":"model","providerName":"provider","routeHash":"h","options":{}}""")
        assertFalse(legacy.waitForCompletion)
        assertFalse(legacy.allowBackgroundCompletion)
        assertEquals("a blue bird", contract.options(input("allow_background_completion" to JsonPrimitive(true)), ImageGenerationRequestState()).prompt)
        assertTrue(runCatching { contract.options(input("allow_background_completion" to JsonPrimitive("true")), ImageGenerationRequestState()) }.isFailure)
    }
}
