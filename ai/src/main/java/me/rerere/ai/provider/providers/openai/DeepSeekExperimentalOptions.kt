package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.*
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.mergeCustomBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

fun Model.supportsDeepSeekFim(): Boolean = parameterModelId().normalizedDeepSeekModelId() in
    setOf("deepseek-flash", "deepseek-v4-pro")

internal fun ProviderSetting.OpenAI.usesDeepSeekBeta(params: TextGenerationParams): Boolean =
    !useResponseApi && isOfficialDeepSeekHost(baseUrl.toHttpUrlOrNull()?.host.orEmpty()) &&
        resolveDeepSeekModelParameterSupport(params.model.parameterModelId()).available &&
        (params.deepSeekOptions.experimentalMode != DeepSeekExperimentalMode.CHAT || params.deepSeekOptions.strictToolCalls)

internal fun ProviderSetting.OpenAI.deepSeekCompletionUrl(params: TextGenerationParams): String {
    if (!usesDeepSeekBeta(params)) return "${baseUrl}${chatCompletionsPath}"
    val base = baseUrl.toHttpUrlOrNull()!!
    require(base.encodedPath.trimEnd('/') in setOf("", "/v1", "/beta") && chatCompletionsPath == "/chat/completions") {
        "DeepSeek 实验性功能需要官方标准地址与默认 /chat/completions 路径。"
    }
    return base.newBuilder().encodedPath(if (params.deepSeekOptions.experimentalMode == DeepSeekExperimentalMode.FIM)
        "/beta/completions" else "/beta/chat/completions").query(null).fragment(null).build().toString()
}

internal fun ProviderSetting.OpenAI.deepSeekDisplayPrefix(params: TextGenerationParams, messages: List<UIMessage>, requestBody: JsonObject? = null): String =
    params.deepSeekOptions.assistantPrefix.takeIf {
        usesDeepSeekBeta(params) && params.deepSeekOptions.experimentalMode == DeepSeekExperimentalMode.PREFIX &&
            messages.lastOrNull()?.role != MessageRole.ASSISTANT &&
            (requestBody == null || ((requestBody["messages"] as? JsonArray)?.lastOrNull() as? JsonObject)
                ?.get("content") == JsonPrimitive(it))
    }.orEmpty()

internal fun JsonObject.withDeepSeekExperimentalOptions(setting: ProviderSetting.OpenAI, params: TextGenerationParams): JsonObject {
    if (!setting.usesDeepSeekBeta(params)) return this
    val options = params.deepSeekOptions
    val fields = toMutableMap()
    if (options.strictToolCalls) {
        val tools = fields["tools"] as? JsonArray
        val functions = tools.orEmpty().mapNotNull { (it as? JsonObject)?.get("function") as? JsonObject }
        val schemas = functions.map { (it["parameters"] as? JsonObject)?.deepSeekStrictSchema() }
        // Strict is all-or-nothing. Optional or unsupported schemas retain their original semantics.
        val strict = functions.isNotEmpty() && functions.size == tools?.size && schemas.all { it != null }
        var index = 0
        if (tools != null) fields["tools"] = JsonArray(tools.map { value ->
            val tool = value as? JsonObject ?: return@map value
            val function = tool["function"] as? JsonObject ?: return@map value
            val schema = schemas[index++]
            JsonObject(tool + ("function" to JsonObject(if (strict)
                function + ("strict" to JsonPrimitive(true)) + ("parameters" to schema!!)
            else function - "strict")))
        })
    }
    if (options.experimentalMode == DeepSeekExperimentalMode.PREFIX) {
        val messages = (fields["messages"] as? JsonArray).orEmpty().toMutableList()
        val last = messages.lastOrNull() as? JsonObject
        require((last?.get("tool_calls") as? JsonArray).isNullOrEmpty()) {
            "请先完成工具调用，再使用 DeepSeek 前缀续写。"
        }
        val thinking = (fields["thinking"] as? JsonObject)?.get("type") != JsonPrimitive("disabled") &&
            fields["reasoning_effort"] != JsonPrimitive("none")
        if (last?.get("role") == JsonPrimitive("assistant")) {
            require(last["content"] is JsonPrimitive && (last["content"] as JsonPrimitive).isString) {
                "DeepSeek 前缀续写只支持纯文字 assistant 消息。"
            }
            messages[messages.lastIndex] = JsonObject(last + ("prefix" to JsonPrimitive(true)))
        } else {
            require(options.assistantPrefix.isNotEmpty() || thinking && options.reasoningPrefix.isNotEmpty()) {
                "请填写 DeepSeek 回复前缀，或在思考模式下填写思考前缀。"
            }
            messages += buildJsonObject {
                put("role", "assistant"); put("content", options.assistantPrefix); put("prefix", true)
                if (thinking && options.reasoningPrefix.isNotEmpty()) put("reasoning_content", options.reasoningPrefix)
            }
        }
        fields["messages"] = JsonArray(messages)
    }
    return JsonObject(fields)
}

/** FIM is text completion, not chat: only the latest user's text is its prompt. */
internal fun buildDeepSeekFimRequest(messages: List<UIMessage>, params: TextGenerationParams, stream: Boolean): JsonObject {
    require(params.model.supportsDeepSeekFim()) { "FIM 实验模式仅支持 deepseek-flash 和 deepseek-v4-pro。" }
    val user = messages.lastOrNull { it.role == MessageRole.USER }
        ?: error("FIM 补全需要一条用户文字消息。")
    require(user.parts.all { it is UIMessagePart.Text }) { "FIM 补全仅接受文字，不支持图片、附件或工具结果。" }
    require(user.toText().isNotBlank()) { "FIM 补全的提示不能为空。" }
    val options = params.deepSeekOptions
    val initial = buildJsonObject {
        put("model", params.model.modelId); put("prompt", user.toText()); put("stream", stream)
        if (options.fimSuffix.isNotEmpty()) put("suffix", options.fimSuffix)
        put("echo", options.fimEcho)
        options.fimLogProbs?.let { put("logprobs", it) }
        params.maxTokens?.let { put("max_tokens", it) }
        params.temperature?.let { put("temperature", it) }
        params.topP?.let { put("top_p", it) }
        val stops = options.stopSequences.filter(String::isNotEmpty).distinct().take(16)
        if (stops.isNotEmpty()) put("stop", JsonArray(stops.map(::JsonPrimitive)))
    }.mergeCustomBody(params.customBody)
    val allowed = setOf("model", "prompt", "suffix", "echo", "logprobs", "max_tokens", "stop", "stream", "stream_options", "temperature", "top_p")
    val fields = initial.filterKeys { it in allowed }.toMutableMap()
    // Custom JSON cannot switch a completion back to chat or desynchronize the transport.
    fields["model"] = JsonPrimitive(params.model.modelId)
    fields["stream"] = JsonPrimitive(stream)
    require((fields["prompt"] as? JsonPrimitive)?.let { it.isString && it.content.isNotBlank() } == true) { "FIM prompt 必须是非空文字。" }
    val suffix = fields["suffix"]?.takeUnless { it == JsonNull }
    require(suffix == null || suffix is JsonPrimitive && suffix.isString) { "FIM suffix 必须是文字。" }
    val echo = (fields["echo"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
    require(echo != null) { "FIM echo 必须是布尔值。" }
    val logprobs = fields["logprobs"]?.takeUnless { it == JsonNull }
    require(logprobs == null || (logprobs as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull in 0..20) { "FIM logprobs 范围为 0–20。" }
    require(!echo || suffix == null && logprobs == null) { "FIM echo 不能与 suffix 或 logprobs 同时使用。" }
    messages.lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT }?.let { partial ->
        require(partial.parts.all { it is UIMessagePart.Text }) { "FIM 只能续写已生成的纯文字。" }
        val prompt = fields["prompt"]!!.jsonPrimitive.content
        val generated = if (echo) partial.toText().removePrefix(prompt) else partial.toText()
        fields["prompt"] = JsonPrimitive(prompt + generated)
        // The conversation already holds the partial answer; never echo it a second time.
        fields["echo"] = JsonPrimitive(false)
    }
    fields["max_tokens"]?.takeUnless { it == JsonNull }?.let { value ->
        require((value as? JsonPrimitive)?.let { !it.isString && (it.intOrNull ?: 0) > 0 } == true) { "FIM max_tokens 必须为正整数。" }
    }
    for (key in listOf("temperature", "top_p")) fields[key]?.takeUnless { it == JsonNull }?.let { value ->
        val number = (value as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
        require(number != null && number.isFinite() && if (key == "temperature") number in 0.0..2.0 else number > 0 && number <= 1) {
            "FIM $key 超出允许范围或不是数字。"
        }
    }
    fields["stop"]?.takeUnless { it == JsonNull }?.let { stop ->
        require(stop is JsonPrimitive && stop.isString || stop is JsonArray && stop.size in 1..16 && stop.all { it is JsonPrimitive && it.isString }) {
            "FIM stop 必须是文字或最多 16 项的文字数组。"
        }
    }
    if (!stream) fields.remove("stream_options")
    return JsonObject(fields)
}

/** Validate only schema positions. Never strip constraints or make optional tool arguments required. */
internal fun JsonObject.deepSeekStrictSchema(): JsonObject? = runCatching {
    val references = mutableListOf<String>()
    fun visit(node: JsonObject): JsonObject {
        val allowed = setOf("type", "properties", "required", "additionalProperties", "items", "enum", "anyOf", "\$ref", "\$defs", "\$def", "definitions",
            "description", "title", "pattern", "format", "const", "default", "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf")
        require(node.keys.all { it in allowed })
        val type = (node["type"] as? JsonPrimitive)?.contentOrNull
        require(node["type"] == null || type in setOf("object", "string", "number", "integer", "boolean", "array"))
        (node["format"] as? JsonPrimitive)?.contentOrNull?.let { require(it in setOf("email", "hostname", "ipv4", "ipv6", "uuid")) }
        val fields = node.toMutableMap()
        for (key in listOf("\$defs", "\$def", "definitions")) (node[key] as? JsonObject)?.let { definitions ->
            fields[key] = JsonObject(definitions.mapValues { visit(it.value.jsonObject) })
        }
        (node["anyOf"] as? JsonArray)?.let { fields["anyOf"] = JsonArray(it.map { child -> visit(child.jsonObject) }) }
        (node["\$ref"] as? JsonPrimitive)?.contentOrNull?.let { require(it == "#" || it.startsWith("#/")); references += it }
        if (type == "object" || node["properties"] != null) {
            val properties = (node["properties"] as? JsonObject) ?: buildJsonObject {}
            val required = (node["required"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
            require(required.toSet() == properties.keys && required.size == properties.size)
            require(node["additionalProperties"] == null || node["additionalProperties"] == JsonPrimitive(false))
            fields["properties"] = JsonObject(properties.mapValues { visit(it.value.jsonObject) })
            fields["required"] = JsonArray(required.map(::JsonPrimitive))
            fields["additionalProperties"] = JsonPrimitive(false)
        }
        if (type == "array") fields["items"] = visit(node["items"]!!.jsonObject)
        require(type != null || node["anyOf"] != null || node["\$ref"] != null || node["enum"] != null || node["properties"] != null)
        return JsonObject(fields)
    }
    require(this["type"] == JsonPrimitive("object"))
    val normalized = visit(this)
    references.forEach { ref ->
        var target: JsonElement = normalized
        if (ref != "#") ref.removePrefix("#/").split('/').forEach { token ->
            target = (target as? JsonObject)?.get(token.replace("~1", "/").replace("~0", "~")) ?: error("Unknown schema reference")
        }
        require(target is JsonObject)
    }
    normalized
}.getOrNull()
