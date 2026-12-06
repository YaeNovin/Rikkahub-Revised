package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.*
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.*
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.ImageGenerationRequestState
import me.rerere.rikkahub.data.model.constrained
import me.rerere.rikkahub.utils.JsonInstant

internal const val IMAGE_PARAMETERS_TOOL_NAME = "get_image_generation_parameters"
internal const val IMAGE_STATUS_TOOL_NAME = "get_image_generation_status"
internal const val IMAGE_PARAMETER_CONTRACT_VERSION = 2
private val imageParameterJson = Json { encodeDefaults = true }

internal fun imageConfigurationId(provider: ProviderSetting, model: Model, constraints: ImageGenerationConstraints) =
    imageToolHash("chat-image-parameters:$IMAGE_PARAMETER_CONTRACT_VERSION:" +
        JsonInstant.encodeToString(provider) + JsonInstant.encodeToString(model) + constraints.toString())

internal fun JsonObject.isCurrentImageParameterResult() =
    (get("contract_version") as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull == IMAGE_PARAMETER_CONTRACT_VERSION

/** Built from the same constraints as the image page, never from chat-model IDs. */
internal class ChatImageParameters(
    val model: Model,
    val constraints: ImageGenerationConstraints,
    val configurationId: String,
    private val access: ImageParameterAccess? = null,
) {
    private val fields = linkedMapOf<String, Pair<String, JsonObject>>()
    init {
        fun add(key: String, group: String, type: String, description: String, block: JsonObjectBuilder.() -> Unit = {}) {
            fields[key] = group to buildJsonObject { put("type", type); put("description", description); block() }
        }
        fun choice(key: String, group: String, values: Set<String>, description: String) {
            if (values.isNotEmpty()) add(key, group, "string", description) { put("enum", JsonArray(values.map(::JsonPrimitive))) }
        }
        fun integer(key: String, group: String, min: Long, max: Long, description: String) =
            add(key, group, "integer", description) { put("minimum", min); put("maximum", max) }
        if (constraints.supportsSize) {
            val ratios = constraints.sizeRequestField == "aspect_ratio"
            val sizes = constraints.supportedSizes.orEmpty()
            choice(if (ratios) "aspect_ratio" else "size", "composition", sizes,
                if (ratios) "Image aspect ratio preset; choose one listed value."
                else "Image size preset; choose one listed value.")
        }
        choice("resolution", "composition", constraints.supportedResolutionValues, "Resolution supported by this image model.")
        if (constraints.supportsOutputCount) integer("count", "composition", 1, constraints.maxOutputImages.toLong(), "Number of images; output format may impose a lower limit.")
        choice("quality", "output", constraints.supportedQualityValues, "Rendering quality.")
        choice("output_format", "output", constraints.supportedOutputFormats, "Image encoding; GIF/SVG have format-specific constraints.")
        choice("background", "output", constraints.supportedBackgroundValues, "Background mode.")
        if (constraints.supportsOutputCompression) integer("output_compression", "output", 0, 100, "Compression quality for supported output formats.")
        constraints.seedRange?.let { integer("seed", "sampling", it.first, it.last, "Reproducible seed where supported.") }
        constraints.stepsRange?.let { integer("steps", "sampling", it.first.toLong(), it.last.toLong(), "Sampling steps.") }
        constraints.guidanceScaleRange?.let { range -> add("guidance_scale", "sampling", "number", "Prompt guidance strength.") {
            put("minimum", range.start); put("maximum", range.endInclusive)
        } }
        if (constraints.supportsNegativePrompt) add("negative_prompt", "sampling", "string", "Content to avoid.") { put("maxLength", 12000) }
        if (constraints.promptEnhancementRequestField != null) add("prompt_enhancement", "enhancement", "boolean", "Enable provider prompt enhancement.")
        choice("prompt_enhancement_mode", "enhancement", constraints.supportedPromptEnhancementModes, "Provider prompt enhancement mode.")
        choice("prompt_optimization_mode", "enhancement", constraints.supportedPromptOptimizationModes, "Provider prompt optimization mode.")
        choice("thinking_level", "enhancement", constraints.supportedThinkingValues, "Image-model reasoning level.")
        if (constraints.supportsImageThinking) add("image_thinking", "enhancement", "boolean", "Enable image planning.")
        if (constraints.supportsWatermark) add("watermark", "output", "boolean", "Provider watermark setting.")
        choice("moderation", "output", constraints.supportedModerationValues, "Provider moderation mode.")
        constraints.safetyToleranceRange?.let { integer("safety_tolerance", "output", it.first.toLong(), it.last.toLong(), "Provider safety tolerance.") }
        choice("sampler", "sampling", constraints.supportedSamplerValues, "Sampling algorithm.")
        choice("style_preset", "output", constraints.supportedStylePresetValues, "Provider style preset.")
        constraints.sequentialImageMax?.let {
            add("sequential_image_generation", "sequence", "boolean", "Enable a related-image sequence.")
            integer("sequential_max_images", "sequence", 1, it.toLong(), "Maximum images in the sequence.")
        }
        if (constraints.supportsGptImage26Options) {
            choice("version", "model", constraints.supportedGptImage26Versions, "Configured image-model variant.")
            choice("complexity", "model", setOf("low", "medium", "high"), "Composition planning complexity.")
            integer("frame_count", "model", 2, 16, "GIF only: frame count.")
            integer("frame_duration_ms", "model", 20, 655350, "GIF only: duration of each frame.")
            add("svg_model", "model", "string", "SVG only: drawing model, if the provider project allows it.") { put("minLength", 1); put("maxLength", 200) }
            choice("svg_reasoning_effort", "model", setOf("none", "minimal", "low", "medium", "high", "xhigh", "max"), "SVG only; requires svg_model.")
        }
        if (constraints.supportsTextResponse) add("include_text_response", "grounding", "boolean", "Include image-model text alongside images.")
        if (constraints.supportsWebSearchGrounding) add("web_search_grounding", "grounding", "boolean", "Enable this image model's web grounding.")
        if (constraints.supportsImageSearchGrounding) add("image_search_grounding", "grounding", "boolean", "Enable this image model's image grounding.")
        if (constraints.supportsSafetySettings) add("safety_settings", "grounding", "object", "Image-model safety thresholds; omitted categories retain the user's settings.") {
            put("properties", buildJsonObject {
                listOf("harassment", "hate_speech", "sexually_explicit", "dangerous_content").forEach { key ->
                    put(key, buildJsonObject { put("type", "string"); put("enum", JsonArray(GeminiSafetyThreshold.entries.map { JsonPrimitive(it.name) })) })
                }
            }); put("additionalProperties", false)
        }
    }

    fun schema(): InputSchema.Obj = InputSchema.Obj(buildJsonObject {
        put("prompt", buildJsonObject { put("type", "string"); put("minLength", 1); put("maxLength", 12000); put("description", "Write the actual visual prompt sent to the image model.") })
        put("configuration_id", buildJsonObject { put("type", "string"); put("description", "Copy from get_image_generation_parameters; required when overriding image options.") })
        fields.filterKeys { access == null || access.contains(configurationId, it) }.forEach { (key, value) -> put(key, value.second) }
        put("wait_for_completion", buildJsonObject { put("type", "boolean"); put("description", "Default false: return the task ID immediately so you can continue working and query progress. True waits inside this tool. Either way, do not finish the response before the task finishes unless the user explicitly allowed background completion.") })
        put("allow_background_completion", buildJsonObject { put("type", "boolean"); put("description", "Default false. True ONLY when the user explicitly requested in advance that the reply may finish before images arrive. Does not cancel image generation.") })
    }, listOf("prompt"))

    fun queryTool() = Tool(
        name = IMAGE_PARAMETERS_TOOL_NAME,
        description = "Query the selected image model's parameter groups, or one group/parameter. Omit selectors for a compact index; this does not generate or change settings.",
        parameters = { InputSchema.Obj(buildJsonObject {
            put("output_format", buildJsonObject { put("type", "string"); put("description", "Optional format for format-specific parameter limits.") })
            listOf("group", "parameter").forEach { key -> put(key, buildJsonObject { put("type", "string"); put("description", "Optional $key from the index; use one selector.") }) }
        }) },
        execute = { input ->
            val args = toolArguments(input, setOf("group", "parameter", "output_format"))
            require(args.keys.count { it in setOf("group", "parameter") } <= 1) { "Choose group or parameter" }
            val group = args["group"]?.stringValue("group")
            val parameter = args["parameter"]?.stringValue("parameter")
            val format = args["output_format"]?.stringValue("output_format")
            require(format == null || format in constraints.supportedOutputFormats) { "Unsupported output format" }
            val view = if (format == null) fields else ChatImageParameters(model, constraints.forOutputFormat(format), configurationId).fields.filterKeys { key ->
                (format == "gif" || key !in setOf("frame_count", "frame_duration_ms")) &&
                    (format == "svg" || key !in setOf("svg_model", "svg_reasoning_effort"))
            }
            require(group == null || view.values.any { it.first == group }) { "Unknown parameter group" }
            require(parameter == null || parameter in view) { "Unknown or unsupported image parameter" }
            if (group != null || parameter != null) access?.allow(configurationId,
                view.filter { (key, value) -> key == parameter || group != null && value.first == group }.keys +
                    if (format != null) setOf("output_format") else emptySet())
            listOf(UIMessagePart.Text(buildJsonObject {
                put("contract_version", IMAGE_PARAMETER_CONTRACT_VERSION)
                put("model", model.modelId); put("configuration_id", configurationId)
                format?.let { put("output_format", it) }
                if (group == null && parameter == null) put("groups", buildJsonObject {
                    view.entries.groupBy { it.value.first }.forEach { (name, values) -> put(name, JsonArray(values.map { JsonPrimitive(it.key) })) }
                }) else put("parameters", buildJsonObject {
                    view.filter { (key, value) -> key == parameter || group != null && value.first == group }.forEach { (key, value) -> put(key, value.second) }
                })
                put("scope", "this_generation_only")
            }.toString()))
        },
    )

    fun options(input: JsonElement, defaults: ImageGenerationRequestState): ImageGenerationRequestState {
        val args = toolArguments(input, schema().properties.keys)
        val prompt = args["prompt"]?.stringValue("prompt")?.trim().orEmpty()
        require(prompt.isNotEmpty() && prompt.length <= 12000) { "图片提示词须为 1–12000 个字符" }
        val options = args.filterKeys { it in fields }.mapValues { (key, value) ->
            // Equivalent typography still selects the same fixed preset.
            if (key == "size" && value is JsonPrimitive && value.isString)
                JsonPrimitive(value.content.replace('X', 'x').replace('×', 'x')) else value
        }
        if (options.isNotEmpty()) require(args["configuration_id"]?.stringValue("configuration_id") == configurationId) {
            "图片模型配置已变化或尚未查询参数，请先调用 get_image_generation_parameters"
        }
        listOf("wait_for_completion", "allow_background_completion").forEach { key ->
            args[key]?.let { require(it is JsonPrimitive && !it.isString && it.booleanOrNull != null) { "$key must be boolean" } }
        }
        val format = options["output_format"]?.jsonPrimitive?.content ?: defaults.outputFormat
        val effective = constraints.forOutputFormat(format)
        val effectiveFields = if (effective == constraints) fields else ChatImageParameters(model, effective, configurationId).fields
        options.forEach { (key, value) ->
            val field = effectiveFields[key] ?: error("$key is not available for this output format")
            validateParameter(value, field.second, key)
        }
        if (format != "gif") require(options.keys.none { it in setOf("frame_count", "frame_duration_ms") }) { "Frame options require GIF output" }
        if (format != "svg") require(options.keys.none { it in setOf("svg_model", "svg_reasoning_effort") }) { "SVG options require SVG output" }
        if ("svg_reasoning_effort" in options) require(!options["svg_model"]?.jsonPrimitive?.content.orEmpty().ifBlank { defaults.gptImage26Options.svgModel.orEmpty() }.isBlank()) { "svg_reasoning_effort requires svg_model" }
        val base = defaults.constrained(effective)
        val state = imageParameterJson.encodeToJsonElement(base).jsonObject.toMutableMap()
        val gpt = state.getValue("gptImage26Options").jsonObject.toMutableMap()
        val gemini = state.getValue("geminiOptions").jsonObject.toMutableMap()
        options.forEach { (key, value) -> when (key) {
            "version", "complexity", "frame_count", "frame_duration_ms", "svg_model", "svg_reasoning_effort" -> gpt[camel(key)] = value
            "include_text_response", "web_search_grounding", "image_search_grounding" -> gemini[camel(key)] = value
            "safety_settings" -> gemini["safetySettings"] = JsonObject(gemini.getValue("safetySettings").jsonObject + value.jsonObject.mapKeys { camel(it.key) })
            "aspect_ratio" -> state["size"] = value
            "size" -> state["size"] = value
            else -> state[camel(key)] = value
        } }
        state["prompt"] = JsonPrimitive(prompt); state["gptImage26Options"] = JsonObject(gpt); state["geminiOptions"] = JsonObject(gemini)
        val result = JsonInstant.decodeFromJsonElement<ImageGenerationRequestState>(JsonObject(state))
        require(validImageToolSize(result.size, effective)) { "图片尺寸或比例不符合所选模型要求" }
        require(result == result.constrained(effective)) { "参数组合不符合当前模型或输出格式，请重新查询参数" }
        return result
    }
}

private fun JsonElement.stringValue(name: String): String {
    require(this is JsonPrimitive && isString) { "$name must be a string" }
    return content
}

private fun camel(value: String) = value.replace(Regex("_([a-z])")) { it.groupValues[1].uppercase() }

private fun validateParameter(value: JsonElement, schema: JsonObject, name: String) {
    when (schema["type"]?.jsonPrimitive?.content) {
        "string" -> {
            val text = value.stringValue(name)
            require(text.length >= (schema["minLength"]?.jsonPrimitive?.int ?: 0) && text.length <= (schema["maxLength"]?.jsonPrimitive?.int ?: 12000)) { "$name has invalid length" }
        }
        "integer", "number" -> {
            require(value is JsonPrimitive && !value.isString && value.doubleOrNull?.isFinite() == true) { "$name must be numeric" }
            if (schema["type"]?.jsonPrimitive?.content == "integer") require(value.longOrNull != null) { "$name must be an integer" }
            val number = value.double
            require(number >= (schema["minimum"]?.jsonPrimitive?.double ?: -Double.MAX_VALUE) && number <= (schema["maximum"]?.jsonPrimitive?.double ?: Double.MAX_VALUE)) { "$name outside supported range" }
        }
        "boolean" -> require(value is JsonPrimitive && !value.isString && value.booleanOrNull != null) { "$name must be boolean" }
        "object" -> {
            require(value is JsonObject) { "$name must be an object" }
            val properties = schema.getValue("properties").jsonObject
            require(value.keys.all { it in properties }) { "Unknown $name field" }
            value.forEach { (key, item) -> validateParameter(item, properties.getValue(key).jsonObject, "$name.$key") }
        }
    }
    (schema["enum"] as? JsonArray)?.let { require(value in it) { "$name is unsupported by this model" } }
}
