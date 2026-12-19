package me.rerere.ai.provider.providers.openai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.core.cappedBudget
import me.rerere.ai.core.cappedEffort
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.withModernVendorOptions
import me.rerere.ai.provider.openAIAuthentication
import me.rerere.ai.provider.officialChatVendor
import me.rerere.ai.provider.OfficialChatVendor
import me.rerere.ai.provider.wireParameters
import me.rerere.ai.provider.modernVendorModel
import me.rerere.ai.provider.hunyuanModel
import me.rerere.ai.provider.isMiniMaxM3
import me.rerere.ai.provider.supportsFunctionCalling
import me.rerere.ai.provider.agnesModelSpec
import me.rerere.ai.provider.withAgnesRequestOptions
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelParameterFamily
import me.rerere.ai.provider.ProviderRequestDiagnostics
import me.rerere.ai.provider.ProviderRequestOperation
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.providerRequestFailure
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.inferParameterFamily
import me.rerere.ai.provider.normalizeCompactVendorModelId
import me.rerere.ai.provider.parameterModelId
import me.rerere.ai.provider.resolveMediaInputSupport
import me.rerere.ai.provider.GatewayType
import me.rerere.ai.provider.RESPONSES_MEDIA_MAX_REQUEST_BYTES
import me.rerere.ai.provider.providers.google.isGeminiModel
import me.rerere.ai.provider.withMiniMaxOptions
import me.rerere.ai.provider.providers.google.isGemini4Model
import me.rerere.ai.provider.providers.google.gemini4DefaultThinking
import me.rerere.ai.provider.resolveReasoningLevelSupport
import me.rerere.ai.provider.supportsReasoningCapability
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.provider.providers.PartGroup
import me.rerere.ai.provider.providers.groupPartsByToolBoundary
import me.rerere.ai.registry.ModelRegistry
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.OpenRouterReasoningMetadata
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.metadataAs
import me.rerere.ai.ui.toMetadata
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.configureReferHeaders
import me.rerere.ai.util.encodeBase64
import me.rerere.ai.util.json
import me.rerere.ai.util.mergeCustomBody
import me.rerere.ai.util.parseErrorDetail
import me.rerere.ai.util.stringSafe
import me.rerere.ai.util.toHeaders
import me.rerere.common.http.await
import me.rerere.common.http.awaitAndUse
import me.rerere.common.http.jsonArrayOrNull
import me.rerere.common.http.jsonObjectOrNull
import me.rerere.common.http.jsonPrimitiveOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import kotlin.time.Clock

private const val TAG = "ChatCompletionsAPI"

private fun isVolcengineArkHost(host: String): Boolean =
    host.startsWith("ark.") && host.endsWith(".volces.com")

private fun String.normalizedReasoningModelId(): String =
    substringAfterLast('/').trim().lowercase().replace(REASONING_MODEL_SEPARATOR, "-")
        .replace(Regex("^(gemini|claude|gpt|chatgpt|grok)(?=\\d)"), "$1-")
        .replace(Regex("^(qwq|qvq)(?=\\d)"), "$1-")
        .replace(Regex("^deepseek(?=[rv]?\\d)"), "deepseek-")
        .normalizeCompactVendorModelId()

private fun String.isQwenFamily(): Boolean =
    startsWith("qwen") || startsWith("qwq") || startsWith("qvq")

private fun String.isQwenThinkingOnlyModel(): Boolean =
    startsWith("qwq-") ||
        startsWith("qvq-") ||
        (startsWith("qwen3-") && contains("-thinking")) ||
        this == "qwen3-7-max-preview" ||
        startsWith("qwen3-7-max-2026-05-17")

private fun String.isDeepSeekFamily(): Boolean = startsWith("deepseek")

private fun String.isDeepSeekV4Model(): Boolean = startsWith("deepseek-v4") || this == "deepseek-flash"

private fun String.isDeepSeekThinkingOnlyModel(): Boolean =
    startsWith("deepseek-r1") || this == "deepseek-reasoner"

private fun String.isDoubaoFamily(): Boolean = startsWith("doubao")

private fun String.supportsVolcengineReasoningEffort(): Boolean =
    startsWith("doubao-seed-1-6") && contains("lite")

private fun ReasoningLevel.deepSeekReasoningEffort(): String = when (this) {
    ReasoningLevel.MINIMAL,
    ReasoningLevel.LOW -> "low"
    ReasoningLevel.MAX -> "max"
    ReasoningLevel.MEDIUM,
    ReasoningLevel.HIGH,
    ReasoningLevel.XHIGH -> "high"
    ReasoningLevel.OFF,
    ReasoningLevel.AUTO -> error("Reasoning effort requires an explicit enabled level")
}

private fun ReasoningLevel.volcengineReasoningEffort(): String = when (this) {
    ReasoningLevel.MINIMAL,
    ReasoningLevel.LOW -> "low"
    ReasoningLevel.MEDIUM -> "medium"
    ReasoningLevel.HIGH,
    ReasoningLevel.XHIGH,
    ReasoningLevel.MAX -> "high"
    ReasoningLevel.OFF,
    ReasoningLevel.AUTO -> error("Reasoning effort requires an explicit enabled level")
}

private fun ReasoningLevel.qwen38ReasoningEffort(): String = when (this) {
    ReasoningLevel.MINIMAL,
    ReasoningLevel.LOW -> "low"
    ReasoningLevel.MEDIUM -> "medium"
    ReasoningLevel.HIGH,
    ReasoningLevel.XHIGH,
    ReasoningLevel.MAX -> "xhigh"
    ReasoningLevel.OFF,
    ReasoningLevel.AUTO -> error("Qwen reasoning effort requires an explicit enabled level")
}

private val REASONING_MODEL_SEPARATOR = Regex("[\\s._]+")

class ChatCompletionsAPI(
    private val client: OkHttpClient,
    private val keyRoulette: KeyRoulette
) : OpenAIImpl {
    override suspend fun generateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = withContext(Dispatchers.IO) {
        val (requestBody, encodedBody) = prepareChatMediaRequest(providerSetting, messages, params, false)

        val request = Request.Builder()
            .url(providerSetting.deepSeekCompletionUrl(params))
            .tag(
                ProviderRequestDiagnostics::class.java,
                requestBody.openAIRequestDiagnostics(
                    providerSetting = providerSetting,
                    operation = ProviderRequestOperation.TEXT_GENERATION,
                    api = if (providerSetting.usesDeepSeekBeta(params) && params.deepSeekOptions.experimentalMode == me.rerere.ai.provider.DeepSeekExperimentalMode.FIM) "fim_completions" else "chat_completions",
                    requestId = params.requestId,
                    toolContextRecovery = params.toolContextRecovery,
                ),
            )
            .headers(params.customHeaders.toHeaders())
            .post(encodedBody.toRequestBody("application/json".toMediaType()))
            .openAIAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        // Network content is captured only by the private, opt-in diagnostic interceptor.

        val bodyStr = client.newCall(request).awaitAndUse { response ->
            if (!response.isSuccessful) {
                val body = response.body?.string()
                throw providerRequestFailure(
                    response = response,
                    cause = null,
                    detail = "Failed to get response: ${response.code} $body",
                )
            }
            response.body?.string() ?: ""
        }
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject

        // 从 JsonObject 中提取必要的信息
        val id = bodyJson["id"]?.jsonPrimitive?.contentOrNull ?: ""
        val model = bodyJson["model"]?.jsonPrimitive?.contentOrNull ?: ""
        val choice = bodyJson["choices"]?.jsonArray?.get(0)?.jsonObject ?: error("choices is null")

        val rawMessage = if (providerSetting.usesDeepSeekBeta(params) && params.deepSeekOptions.experimentalMode == me.rerere.ai.provider.DeepSeekExperimentalMode.FIM) {
            buildJsonObject { put("role", "assistant"); put("content", choice["text"]?.jsonPrimitive?.contentOrNull.orEmpty()) }
        } else choice["message"]?.jsonObject ?: throw Exception("message is null")
        val prefix = providerSetting.deepSeekDisplayPrefix(params, messages, requestBody)
        val returnedText = rawMessage["content"]?.jsonPrimitiveOrNull?.contentOrNull.orEmpty()
        val message = if (prefix.isEmpty() || returnedText.isEmpty() || returnedText.startsWith(prefix)) rawMessage
            else JsonObject(rawMessage + ("content" to JsonPrimitive(prefix + returnedText)))
        val finishReason = choice["finish_reason"]
            ?.jsonPrimitive
            ?.content
            ?: "unknown"
        val usage = parseTokenUsage(bodyJson["usage"] as? JsonObject)

        TextGenerationResult(
            id = id,
            model = model,
            message = parseMessage(message),
            finishReason = finishReason,
            usage = usage
        )
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = callbackFlow {
        val (requestBody, encodedBody) = prepareChatMediaRequest(providerSetting, messages, params, true)

        val request = Request.Builder()
            .url(providerSetting.deepSeekCompletionUrl(params))
            .tag(
                ProviderRequestDiagnostics::class.java,
                requestBody.openAIRequestDiagnostics(
                    providerSetting = providerSetting,
                    operation = ProviderRequestOperation.STREAM_TEXT,
                    api = if (providerSetting.usesDeepSeekBeta(params) && params.deepSeekOptions.experimentalMode == me.rerere.ai.provider.DeepSeekExperimentalMode.FIM) "fim_completions" else "chat_completions",
                    requestId = params.requestId,
                    toolContextRecovery = params.toolContextRecovery,
                ),
            )
            .headers(params.customHeaders.toHeaders())
            .post(encodedBody.toRequestBody("application/json".toMediaType()))
            .openAIAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
            .addHeader("Content-Type", "application/json")
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        // Network content is captured only by the private, opt-in diagnostic interceptor.

        // just for debugging response body
        // Raw network content is not written to stdout.

        val decoder = ChatCompletionsStreamDecoder(
            fim = providerSetting.usesDeepSeekBeta(params) && params.deepSeekOptions.experimentalMode == me.rerere.ai.provider.DeepSeekExperimentalMode.FIM,
            textPrefix = providerSetting.deepSeekDisplayPrefix(params, messages, requestBody),
        )

        fun sendChunks(chunks: Iterable<StreamChunk>) {
            chunks.forEach { chunk ->
                trySend(chunk).onFailure { e ->
                    // Network content is captured only by the private, opt-in diagnostic interceptor.
                }
            }
        }

        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                // Network content is captured only by the private, opt-in diagnostic interceptor.
                try {
                    val result = decoder.accept(SseEvent(id = id, event = type, data = data))
                    sendChunks(result.chunks)
                    if (result.completed) close()
                } catch (e: Throwable) {
                    close(e)
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                var detail = t?.message

                // Failure propagates to the structured application diagnostics.
                // Raw network content is not written to stdout.

                val bodyRaw = response?.body?.stringSafe()
                try {
                    if (!bodyRaw.isNullOrBlank()) {
                        val bodyElement = Json.parseToJsonElement(bodyRaw)
                        // Raw network content is not written to stdout.
                        detail = bodyElement.parseErrorDetail().message ?: bodyRaw
                        // Network content is captured only by the private, opt-in diagnostic interceptor.
                    }
                } catch (e: Throwable) {
                    // Network content is captured only by the private, opt-in diagnostic interceptor.
                    // Failure propagates to the structured application diagnostics.
                } finally {
                    close(providerRequestFailure(response, t, detail ?: bodyRaw))
                }
            }

            override fun onClosed(eventSource: EventSource) {
                try {
                    sendChunks(decoder.onClosed())
                    close()
                } catch (error: Throwable) {
                    close(error)
                }
            }
        }

        val eventSource = EventSources.createFactory(client).newEventSource(request, listener)

        awaitClose {
            // Raw network content is not written to stdout.
            eventSource.cancel()
        }
        // trySend 在缓冲满时会静默丢弃 delta，导致回复中间缺字 (#1295)，因此缓冲必须无界
    }.buffer(Channel.UNLIMITED)

    private fun buildChatCompletionRequest(
        messages: List<UIMessage>,
        params: TextGenerationParams,
        providerSetting: ProviderSetting.OpenAI,
        stream: Boolean = false,
    ): JsonObject = buildMediaChatCompletionRequest(messages, params, providerSetting, stream)

    private suspend fun prepareChatMediaRequest(
        provider: ProviderSetting.OpenAI, messages: List<UIMessage>, params: TextGenerationParams, stream: Boolean,
    ): Pair<JsonObject, ByteArray> = withContext(Dispatchers.IO) {
        val context = currentCoroutineContext()
        val body = buildMediaChatCompletionRequest(messages, params, provider, stream) { context.ensureActive() }
        context.ensureActive()
        val bytes = json.encodeToString(body).toByteArray(Charsets.UTF_8)
        if (params.model.isGeminiModel() && messages.any { it.parts.any { part -> part is UIMessagePart.Audio || part is UIMessagePart.Video } }) {
            require(bytes.size <= RESPONSES_MEDIA_MAX_REQUEST_BYTES) {
                "包含音频的 Chat Completions 请求超过 20 MiB（包括 Base64、文字及图片），请减少附件或上下文。"
            }
        }
        context.ensureActive()
        body to bytes
    }

    internal fun buildMediaChatCompletionRequest(
        messages: List<UIMessage>, params: TextGenerationParams, providerSetting: ProviderSetting.OpenAI,
        stream: Boolean = false, checkCancelled: () -> Unit = {},
    ): JsonObject {
        params.model.agnesModelSpec()?.let { spec ->
            require(messages.none { message -> message.parts.any {
                it is UIMessagePart.Audio || (it is UIMessagePart.Video && !spec.videoInput)
            } }) { "此 Agnes 模型不支持当前音频或视频输入。" }
        }
        if (isGpt63AstraModel(params.model.parameterModelId()) &&
            messages.any { message -> message.parts.any { it is UIMessagePart.Audio || it is UIMessagePart.Video } }
        ) {
            error("GPT-6.3 Astra 的音频输入需要 OpenAI Responses API。请启用 Responses 并使用官方 OpenAI 端点。")
        }
        if (isSubQSavant14Model(params.model.parameterModelId())) {
            require(!messages.any { message -> message.parts.any { it is UIMessagePart.Audio || it is UIMessagePart.Video } }) {
                "SubQ Savant 1.4 仅支持文字和图片输入，不支持音频或视频。"
            }
        }
        if (providerSetting.usesDeepSeekBeta(params) && params.deepSeekOptions.experimentalMode == me.rerere.ai.provider.DeepSeekExperimentalMode.FIM) {
            providerSetting.deepSeekCompletionUrl(params) // Validate the route before replacing the body.
            return buildDeepSeekFimRequest(messages, params, stream)
        }
        val host = providerSetting.baseUrl.toHttpUrl().host
        val isOpenRouter = host == "openrouter.ai"
        val parameterModelId = params.model.parameterModelId()
        val modelSupport = resolveOpenAIModelParameterSupport(parameterModelId)
        val parameterFamily = params.model.inferParameterFamily() ?: ModelParameterFamily.OPENAI
        val grokSupport = resolveGrokModelParameterSupport(parameterModelId)
        val media = if (params.model.isGeminiModel()) prepareResponsesMedia(messages,
            resolveMediaInputSupport(params.model, providerSetting, providerSetting.gatewayType.takeUnless { it == GatewayType.AUTO }),
            checkCancelled).mapValues { (_, part) ->
                require(part["type"] == JsonPrimitive("input_file")) { "当前 Chat Completions 路径不支持此媒体输入。" }
                buildJsonObject {
                    put("type", "file")
                    put("file", buildJsonObject {
                        put("filename", part.getValue("filename"))
                        put("file_data", part.getValue("file_data"))
                    })
                }
            } else emptyMap()
        val useFunctionTools =
            (params.model.supportsFunctionCalling() ||
                resolveDeepSeekModelParameterSupport(parameterModelId).available) &&
                params.tools.isNotEmpty() &&
                (!isOfficialOpenAIHost(host) || supportsOpenAIChatTools(params))
        return buildJsonObject {
            put("model", params.model.modelId)
            put(
                "messages",
                buildMessages(
                    messages = messages,
                    includeHistoryReasoning = providerSetting.includeHistoryReasoning ||
                        officialChatVendor(providerSetting.baseUrl) == OfficialChatVendor.MIMO ||
                        (me.rerere.ai.provider.isTencentTokenHub(providerSetting.baseUrl) && params.model.hunyuanModel() != null),
                    includeOpenRouterReasoningDetails = isOpenRouter,
                    supportInputModalities = params.model.inputModalities,
                    deepSeekImageDetail = params.deepSeekImageDetail(),
                    qwenVideoInput = params.model.agnesModelSpec()?.videoInput == true || (isAlibabaModelStudioHost(host) && isQwen4Max(parameterModelId)) ||
                        officialChatVendor(providerSetting.baseUrl) in setOf(OfficialChatVendor.MIMO, OfficialChatVendor.MINIMAX),
                    mimoAudioInput = officialChatVendor(providerSetting.baseUrl) == OfficialChatVendor.MIMO,
                    mediaParts = media,
                )
            )

            if (isModelAllowTemperature(params)) {
                if (params.temperature != null) put("temperature", params.temperature)
            }
            val deepSeekSupport = resolveDeepSeekModelParameterSupport(parameterModelId)
            params.topP?.let { topP ->
                when {
                    deepSeekSupport.available && params.reasoningLevel.isEnabled ->
                        put("top_p", topP.coerceIn(0.95f, 1f))
                    deepSeekSupport.available -> Unit // ignored by DeepSeek in non-thinking mode
                    isModelAllowTemperature(params) -> put("top_p", topP)
                }
            }
            val deepSeekMaxTokens = params.deepSeekMaxOutputTokens()
            if ((deepSeekMaxTokens != null || params.maxTokens != null) &&
                (!params.usesQwenStructuredOutput() || isQwen4Max(parameterModelId))) {
                val tokenLimitKey = if (
                    ModelRegistry.OPENAI_O_MODELS.match(params.model.parameterModelId()) ||
                    isOpenAIGpt5Model(params.model.parameterModelId()) ||
                    grokSupport.available ||
                    (host in setOf("api.moonshot.cn", "api.moonshot.ai") &&
                        params.model.modernVendorModel() in setOf(me.rerere.ai.provider.ModernVendorModel.KIMI_K3, me.rerere.ai.provider.ModernVendorModel.KIMI_K27)) ||
                    (me.rerere.common.http.MiniMaxEndpoints.isOfficialHost(host) && params.model.isMiniMaxM3())
                ) {
                    "max_completion_tokens"
                } else {
                    "max_tokens"
                }
                put(tokenLimitKey, deepSeekMaxTokens ?: params.maxTokens)
            }

            if (modelSupport.available || parameterFamily == ModelParameterFamily.OPENAI) {
                params.openAIOptions.verbosity.apiValue
                    ?.takeIf { modelSupport.supportsVerbosity }
                    ?.let { put("verbosity", it) }
                params.openAIOptions.serviceTier.apiValue
                    ?.takeIf {
                        it != "ultrafast" ||
                            (isUltrafastOpenAIHost(host) && modelSupport.supportsUltrafast)
                    }
                    ?.let { put("service_tier", it) }
                if (useFunctionTools) {
                    params.openAIOptions.parallelToolCalls.apiValue?.let {
                        put("parallel_tool_calls", it)
                    }
                    params.openAIOptions.toolChoice.apiValue?.let { put("tool_choice", it) }
                }
            }
            applyGrokChatOptions(params = params, hasFunctionTools = useFunctionTools)
            applyQwenChatOptions(
                params = params,
                hasFunctionTools = useFunctionTools,
                stream = stream,
                hasImageInput = messages.any { message ->
                    message.parts.any { it is UIMessagePart.Image }
                },
            )
            applyDeepSeekChatOptions(params = params, hasFunctionTools = useFunctionTools)
            applyCompatibleGeminiChatOptions(params = params)
            applyCompatibleClaudeChatOptions(
                params = params,
                hasFunctionTools = useFunctionTools,
            )

            put("stream", stream)
            if (stream) {
                if (host != "api.mistral.ai") { // mistral 不支持 stream_options
                    put("stream_options", buildJsonObject {
                        put("include_usage", true)
                    })
                }
            }

            // open router适配
            if(isOpenRouter) {
                if(params.model.outputModalities.contains(Modality.IMAGE)) {
                    put("modalities", buildJsonArray {
                        add("image")
                        add("text")
                    })
                }
            }

            if (params.model.supportsReasoningCapability()) {
                val level = resolveReasoningLevelSupport(params.model, providerSetting)
                    .coerce(params.reasoningLevel)
                when {
                    host == "openrouter.ai" -> {
                        // https://openrouter.ai/docs/use-cases/reasoning-tokens
                        put("reasoning", buildJsonObject {
                            when (level) {
                                ReasoningLevel.OFF -> put("effort", "none")
                                ReasoningLevel.AUTO -> put("enabled", true)
                                else -> put("effort", level.cappedEffort(ReasoningLevel.XHIGH)!!)
                            }
                        })
                    }

                    grokSupport.available -> {
                        grokSupport.reasoningEffort(level)?.let { put("reasoning_effort", it) }
                    }

                    isAlibabaModelStudioHost(host) -> {
                        // Chat Completions uses enable_thinking/thinking_budget for Qwen.
                        // Alibaba-hosted DeepSeek V4 uses reasoning_effort instead of a token budget.
                        val modelId = parameterModelId.normalizedReasoningModelId()
                        when {
                            modelId.isDeepSeekThinkingOnlyModel() -> Unit
                            modelId.isDeepSeekFamily() -> {
                                put("enable_thinking", level.isEnabled)
                                if (
                                    modelId.isDeepSeekV4Model() &&
                                    level.isEnabled &&
                                    level != ReasoningLevel.AUTO
                                ) {
                                    put("reasoning_effort", level.effort)
                                }
                            }
                            isQwen4Max(modelId) -> {
                                put("enable_thinking", level.isEnabled)
                                if (level.isEnabled && level != ReasoningLevel.AUTO) {
                                    put("reasoning_effort", when (level) {
                                        ReasoningLevel.LOW, ReasoningLevel.MINIMAL -> "low"
                                        ReasoningLevel.XHIGH, ReasoningLevel.MAX -> "xhigh"
                                        else -> "high"
                                    })
                                }
                            }
                            modelId.startsWith("qwen3-8") -> {
                                put("enable_thinking", level.isEnabled)
                                if (level.isEnabled && level != ReasoningLevel.AUTO) {
                                    put("reasoning_effort", level.qwen38ReasoningEffort())
                                }
                            }
                            modelId.isQwenThinkingOnlyModel() -> {
                                if (level.isEnabled && level != ReasoningLevel.AUTO) {
                                    put("thinking_budget", level.cappedBudget(ReasoningLevel.MAX.budgetTokens)!!)
                                }
                            }
                            else -> {
                                put("enable_thinking", level.isEnabled)
                                if (level.isEnabled && level != ReasoningLevel.AUTO) {
                                    put("thinking_budget", level.cappedBudget(ReasoningLevel.MAX.budgetTokens)!!)
                                }
                            }
                        }
                    }

                    isVolcengineArkHost(host) -> {
                        put("thinking", buildJsonObject {
                            put("type", if (!level.isEnabled) "disabled" else "enabled")
                        })
                        val modelId = parameterModelId.normalizedReasoningModelId()
                        if (
                            level.isEnabled &&
                            level != ReasoningLevel.AUTO &&
                            modelId.supportsVolcengineReasoningEffort()
                        ) {
                            put("reasoning_effort", level.volcengineReasoningEffort())
                        }
                    }

                    isOfficialOpenAIHost(host) -> {
                        if (level != ReasoningLevel.AUTO) {
                            put(
                                "reasoning_effort",
                                level.cappedEffort(
                                    resolveOpenAIMaximumReasoningEffort(parameterModelId)
                                )!!,
                            )
                        }
                    }

                    host == "api.mistral.ai" -> {
                        // Mistral 不支持
                    }

                    host == "chat.intern-ai.org.cn" -> {
                        // 书生
                        // https://internlm.intern-ai.org.cn/api/document?lang=zh
                        put("thinking_mode", level.isEnabled)
                    }

                    host == "api.siliconflow.cn" -> {
                        // https://docs.siliconflow.cn/cn/userguide/capabilities/reasoning#3-1-api-%E5%8F%82%E6%95%B0
                        val modelId = params.model.modelId
                        val siliconflowThinkingModels = setOf(
                            "Pro/moonshotai/Kimi-K2.5",
                            "Pro/zai-org/GLM-5",
                            "Pro/zai-org/GLM-5.1",
                            "Pro/zai-org/GLM-4.7",
                            "deepseek-ai/DeepSeek-V3.2",
                            "Pro/deepseek-ai/DeepSeek-V3.2",
                            "Qwen/Qwen3.5-397B-A17B",
                            "Qwen/Qwen3.5-122B-A10B",
                            "Qwen/Qwen3.5-35B-A3B",
                            "Qwen/Qwen3.5-27B",
                            "Qwen/Qwen3.5-9B",
                            "Qwen/Qwen3.5-4B",
                            "zai-org/GLM-4.6",
                            "Qwen/Qwen3-8B",
                            "Qwen/Qwen3-14B",
                            "Qwen/Qwen3-32B",
                            "Qwen/Qwen3-30B-A3B",
                            "tencent/Hunyuan-A13B-Instruct",
                            "zai-org/GLM-4.5V",
                            "deepseek-ai/DeepSeek-V3.1-Terminus",
                            "Pro/deepseek-ai/DeepSeek-V3.1-Terminus",
                            "deepseek-ai/DeepSeek-V4-Flash",
                            "Pro/deepseek-ai/DeepSeek-V4-Flash",
                            "deepseek-ai/DeepSeek-V4-Pro",
                            "Pro/deepseek-ai/DeepSeek-V4-Pro",
                        )
                        if (modelId in siliconflowThinkingModels) {
                            put("enable_thinking", level.isEnabled)
                        }
                    }

                    host == "aiping.cn" -> {
                        put("enable_thinking", level.isEnabled)
                    }

                    host == "open.bigmodel.cn" -> {
                        put("thinking", buildJsonObject {
                            put("type", if (!level.isEnabled) "disabled" else "enabled")
                        })
                    }

                    host == "api.moonshot.cn" -> {
                        put("thinking", buildJsonObject {
                            put("type", if (!level.isEnabled) "disabled" else "enabled")
                            // K2.6 的 thinking.keep 默认为 null（忽略历史思考），思考开启时
                            // 需显式传 "all" 才是保留式思考；文档推荐与 enabled 搭配（#1586）
                            if (level.isEnabled && ModelRegistry.KIMI_K2_6.match(params.model.parameterModelId())) {
                                put("keep", "all")
                            }
                        })
                    }

                    host == DEEPSEEK_API_HOST -> {
                        val modelId = parameterModelId.normalizedReasoningModelId()
                        if (!modelId.isDeepSeekThinkingOnlyModel()) {
                            put("thinking", buildJsonObject {
                                put("type", if (!level.isEnabled) "disabled" else "enabled")
                            })
                            if (
                                modelId.isDeepSeekV4Model() &&
                                level.isEnabled &&
                                level != ReasoningLevel.AUTO
                            ) {
                                put("reasoning_effort", level.deepSeekReasoningEffort())
                            }
                        }
                    }

                    host == "integrate.api.nvidia.com" -> {
                        if (parameterModelId.normalizedReasoningModelId().isDeepSeekV4Model()) {
                            if (level != ReasoningLevel.AUTO) {
                                val effort = when (level) {
                                    ReasoningLevel.XHIGH,
                                    ReasoningLevel.MAX -> "max"
                                    ReasoningLevel.OFF -> "none"
                                    else -> "high"
                                }
                                put("reasoning_effort", effort)
                            }
                        } else {
                            if (level != ReasoningLevel.AUTO) {
                                put(
                                    "reasoning_effort",
                                    if (level == ReasoningLevel.OFF) {
                                        "low"
                                    } else {
                                        level.cappedEffort(ReasoningLevel.HIGH)!!
                                    }
                                )
                            }
                        }
                    }

                    host == "opencode.ai" -> {
                        if (level != ReasoningLevel.AUTO) {
                            put("reasoning_effort", level.cappedEffort(ReasoningLevel.XHIGH)!!)
                        }
                    }

                    else -> {
                        val modelId = parameterModelId.normalizedReasoningModelId()
                        when {
                            modelId.startsWith("qwen3-8") -> {
                                if (level != ReasoningLevel.AUTO) {
                                    put(
                                        "reasoning_effort",
                                        if (level == ReasoningLevel.OFF) {
                                            ReasoningLevel.OFF.effort
                                        } else {
                                            level.qwen38ReasoningEffort()
                                        },
                                    )
                                }
                            }

                            modelId.isQwenFamily() -> {
                                put("enable_thinking", level.isEnabled)
                                if (level.isEnabled && level != ReasoningLevel.AUTO) {
                                    put("thinking_budget", level.cappedBudget(ReasoningLevel.MAX.budgetTokens)!!)
                                }
                            }

                            modelId.isDeepSeekV4Model() -> {
                                put("thinking", buildJsonObject {
                                    put("type", if (level.isEnabled) "enabled" else "disabled")
                                })
                                if (level.isEnabled && level != ReasoningLevel.AUTO) {
                                    put("reasoning_effort", level.deepSeekReasoningEffort())
                                }
                            }

                            modelId.isDeepSeekFamily() || modelId.isDoubaoFamily() -> Unit
                            level != ReasoningLevel.AUTO -> put("reasoning_effort", level.effort)
                        }
                    }
                }
            }

            if (useFunctionTools) {
                putJsonArray("tools") {
                    params.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put(
                                    "parameters",
                                    tool.wireParameters()
                                )
                            })
                        })
                    }
                }
            }
        }.mergeCustomBody(params.customBody).withModernVendorOptions(params, "chat").withMiniMaxOptions(params, "chat")
            .withNewOfficialModelOptions(params, host, responses = false)
            .withCompatibleCurrentClaudeOptions(params, responses = false)
            .withOfficialChatContract(providerSetting, params, responses = false).let { body ->
            if (params.model.isGemini4Model()) {
                val level = resolveReasoningLevelSupport(params.model, providerSetting).coerce(params.reasoningLevel)
                val effort = if (level == ReasoningLevel.AUTO) params.model.gemini4DefaultThinking() else level.effort
                val filtered = body.filterKeys { it !in setOf("temperature", "top_p", "top_k", "n", "presence_penalty", "frequency_penalty", "cached_content", "cachedContent") }
                if (host == "openrouter.ai") JsonObject(filtered + ("reasoning" to buildJsonObject { put("effort", effort) }))
                else JsonObject(filtered + ("reasoning_effort" to JsonPrimitive(effort)))
            } else body
        }.withDeepSeekExperimentalOptions(providerSetting, params).withAgnesRequestOptions(params, "chat")
    }

    private fun isModelAllowTemperature(params: TextGenerationParams): Boolean {
        val model = params.model
        val isMoonshotRestricted = ModelRegistry.KIMI_K2_5.match(model.parameterModelId()) ||
                ModelRegistry.KIMI_K2_6.match(model.parameterModelId()) ||
                ModelRegistry.KIMI_K3.match(model.parameterModelId()) ||
                ModelRegistry.KIMI_K3_ALIAS.match(model.parameterModelId())
        return !ModelRegistry.OPENAI_O_MODELS.match(model.parameterModelId()) &&
               !isSubQSavant14Model(model.parameterModelId()) &&
               !model.isGemini4Model() &&
               allowsOpenAISampling(params) &&
               !isMoonshotRestricted &&
               !params.usesDeepSeekThinkingMode()
    }

    private fun buildMessages(
        messages: List<UIMessage>,
        includeHistoryReasoning: Boolean = true,
        includeOpenRouterReasoningDetails: Boolean = false,
        supportInputModalities: List<Modality> = listOf(Modality.TEXT, Modality.IMAGE),
        deepSeekImageDetail: String? = null,
        qwenVideoInput: Boolean,
        mimoAudioInput: Boolean = false,
        mediaParts: Map<UIMessagePart, JsonObject> = emptyMap(),
    ) = buildJsonArray {
        val filteredMessages = messages.filter { it.isValidToUpload() }

        filteredMessages.forEach { message ->
            if (message.role == MessageRole.ASSISTANT) {
                addAssistantMessages(
                    message = message,
                    includeReasoning = includeHistoryReasoning,
                    includeOpenRouterReasoningDetails = includeOpenRouterReasoningDetails,
                    supportInputModalities = supportInputModalities,
                )
            } else {
                addNonAssistantMessage(message, deepSeekImageDetail, qwenVideoInput, mimoAudioInput, mediaParts)
            }
        }
    }

    @Suppress("unused")
    private fun buildMessages(
        messages: List<UIMessage>, includeHistoryReasoning: Boolean,
        includeOpenRouterReasoningDetails: Boolean, supportInputModalities: List<Modality>,
        deepSeekImageDetail: String?,
    ) = buildMessages(messages, includeHistoryReasoning, includeOpenRouterReasoningDetails,
        supportInputModalities, deepSeekImageDetail, false)

    @Suppress("unused")
    private fun buildMessages(
        messages: List<UIMessage>,
        includeHistoryReasoning: Boolean,
        includeOpenRouterReasoningDetails: Boolean,
        supportInputModalities: List<Modality>,
    ) = buildMessages(
        messages = messages,
        includeHistoryReasoning = includeHistoryReasoning,
        includeOpenRouterReasoningDetails = includeOpenRouterReasoningDetails,
        supportInputModalities = supportInputModalities,
        deepSeekImageDetail = null,
    )

    private fun JsonArrayBuilder.addAssistantMessages(
        message: UIMessage,
        includeReasoning: Boolean,
        includeOpenRouterReasoningDetails: Boolean,
        supportInputModalities: List<Modality>,
    ) {
        val groups = groupPartsByToolBoundary(message.parts)
        val contentBuffer = mutableListOf<UIMessagePart>()
        var reasoningPart: UIMessagePart.Reasoning? = null

        for (group in groups) {
            when (group) {
                is PartGroup.Content -> {
                    // 从当前 group 中提取 reasoning（保持顺序）
                    if (includeReasoning) {
                        group.parts.filterIsInstance<UIMessagePart.Reasoning>().firstOrNull()?.let {
                            reasoningPart = it
                        }
                    }
                    group.parts
                        .filter { it is UIMessagePart.Text || it is UIMessagePart.Image }
                        .forEach { contentBuffer.add(it) }
                }

                is PartGroup.Tools -> {
                    // 输出 assistant 消息（包含累积的内容 + tool_calls）
                    buildAssistantMessageJson(
                        contentParts = contentBuffer,
                        tools = group.tools,
                        reasoningPart = reasoningPart,
                        includeOpenRouterReasoningDetails = includeOpenRouterReasoningDetails,
                    )?.let { assistantMessage ->
                        add(assistantMessage)
                    }
                    contentBuffer.clear()
                    reasoningPart = null // 清空，下一个 group 可能有新的 reasoning

                    // 紧跟 tool 结果消息
                    group.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("role", "tool")
                            put("tool_call_id", tool.toolCallId)
                            put("content", tool.toToolResultContent(supportInputModalities))
                        })
                    }
                }
            }
        }

        // 输出剩余内容
        if (contentBuffer.isNotEmpty() || reasoningPart != null) {
            buildAssistantMessageJson(
                contentParts = contentBuffer,
                tools = emptyList(),
                reasoningPart = reasoningPart,
                includeOpenRouterReasoningDetails = includeOpenRouterReasoningDetails,
            )?.let { assistantMessage ->
                add(assistantMessage)
            }
        }
    }

    private fun buildAssistantMessageJson(
        contentParts: List<UIMessagePart>,
        tools: List<UIMessagePart.Tool>,
        reasoningPart: UIMessagePart.Reasoning?,
        includeOpenRouterReasoningDetails: Boolean,
    ): JsonObject? {
        val hasUsableContent = contentParts.any { part ->
            when (part) {
                is UIMessagePart.Text -> part.text.isNotBlank()
                is UIMessagePart.Image -> part.url.isNotBlank()
                else -> false
            }
        }
        val reasoningDetails = if (includeOpenRouterReasoningDetails) {
            reasoningPart?.metadataAs<OpenRouterReasoningMetadata>()?.reasoningDetails
        } else {
            null
        }
        val hasReasoning = !reasoningPart?.reasoning.isNullOrBlank() || !reasoningDetails.isNullOrEmpty()
        if (!hasUsableContent && !hasReasoning && tools.isEmpty()) {
            return null
        }

        return buildJsonObject {
            put("role", "assistant")

            // reasoning_content
            if (hasReasoning) {
                if (!reasoningDetails.isNullOrEmpty()) {
                    put("reasoning_details", reasoningDetails)
                } else {
                    put("reasoning_content", reasoningPart?.reasoning.orEmpty())
                }
            }

            // content
            if (contentParts.isEmpty()) {
                put("content", "")
            } else if (contentParts.size == 1 && contentParts[0] is UIMessagePart.Text) {
                put("content", (contentParts[0] as UIMessagePart.Text).text)
            } else {
                putJsonArray("content") {
                    contentParts.forEach { part ->
                        when (part) {
                            is UIMessagePart.Text -> {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", part.text)
                                })
                            }

                            is UIMessagePart.Image -> {
                                add(buildJsonObject {
                                    part.encodeBase64().onSuccess { encodedImage ->
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject {
                                            put("url", encodedImage.base64)
                                        })
                                    }.onFailure {
                                        // Failure propagates to the structured application diagnostics.
                                        put("type", "text")
                                        put("text", "")
                                    }
                                })
                            }

                            else -> {}
                        }
                    }
                }
            }

            // tool_calls
            if (tools.isNotEmpty()) {
                put("tool_calls", buildJsonArray {
                    tools.forEach { tool ->
                        add(buildJsonObject {
                            put("id", tool.toolCallId)
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tool.toolName)
                                // 使用 inputAsJson() 归一化，避免流式中断导致的残缺 JSON 被发送
                                put("arguments", tool.inputAsJson().toString())
                            })
                        })
                    }
                })
            }
        }
    }

    private fun JsonArrayBuilder.addNonAssistantMessage(
        message: UIMessage,
        deepSeekImageDetail: String?,
        qwenVideoInput: Boolean,
        mimoAudioInput: Boolean,
        mediaParts: Map<UIMessagePart, JsonObject> = emptyMap(),
    ) {
        add(buildJsonObject {
            put("role", JsonPrimitive(message.role.name.lowercase()))

            if (message.parts.isOnlyTextPart()) {
                put("content", message.parts.filterIsInstance<UIMessagePart.Text>().first().text)
            } else {
                putJsonArray("content") {
                    message.parts.forEach { part ->
                        when (part) {
                            is UIMessagePart.Text -> {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", part.text)
                                })
                            }

                            is UIMessagePart.Image -> {
                                add(buildJsonObject {
                                    part.encodeBase64().onSuccess { encodedImage ->
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject {
                                            put("url", encodedImage.base64)
                                            deepSeekImageDetail?.let { put("detail", it) }
                                        })
                                    }.onFailure {
                                        // Failure propagates to the structured application diagnostics.
                                        put("type", "text")
                                        put("text", "")
                                    }
                                })
                            }

                            is UIMessagePart.Video -> if (qwenVideoInput) {
                                val videoUrl = if (part.url.startsWith("https://") || part.url.startsWith("http://") || part.url.startsWith("data:") || part.url.startsWith("mm_file://")) part.url
                                    else part.encodeBase64().getOrThrow().base64
                                add(buildJsonObject {
                                    put("type", "video_url")
                                    put("video_url", buildJsonObject { put("url", videoUrl) })
                                })
                            }

                            is UIMessagePart.Audio -> if (mediaParts.containsKey(part)) {
                                add(mediaParts.getValue(part))
                            } else if (mimoAudioInput) {
                                val audio = if (part.url.startsWith("https://") || part.url.startsWith("http://") || part.url.startsWith("data:")) part.url
                                    else part.encodeBase64().getOrThrow().base64
                                add(buildJsonObject {
                                    put("type", "input_audio")
                                    put("input_audio", buildJsonObject { put("data", audio) })
                                })
                            }

                            else -> {}
                        }
                    }
                }
            }
        })
    }

    private fun UIMessagePart.Tool.toToolResultContent(supportInputModalities: List<Modality>): JsonElement {
        // 只考虑文字和图片;只有模型支持图片输入时,图片才作为多模态内容回传,否则以文本占位,避免发给不支持的模型报错
        val supportsImageInput = Modality.IMAGE in supportInputModalities
        val hasImageToSend = output.any { it is UIMessagePart.Image && supportsImageInput }
        return if (!hasImageToSend) {
            JsonPrimitive(output.mapNotNull { part ->
                when (part) {
                    is UIMessagePart.Text -> part.text
                    is UIMessagePart.Image -> "[Image output omitted: current model does not support image input]"
                    else -> null
                }
            }.joinToString("\n"))
        } else {
            buildJsonArray {
                output.forEach { part ->
                    when (part) {
                        is UIMessagePart.Text -> {
                            if (part.text.isNotBlank()) {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", part.text)
                                })
                            }
                        }

                        is UIMessagePart.Image -> {
                            add(buildJsonObject {
                                part.encodeBase64().onSuccess { encodedImage ->
                                    put("type", "image_url")
                                    put("image_url", buildJsonObject {
                                        put("url", encodedImage.base64)
                                    })
                                }.onFailure {
                                    // Network content is captured only by the private, opt-in diagnostic interceptor.
                                    put("type", "text")
                                    put("text", "Error: Failed to encode image to base64")
                                }
                            })
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    private fun parseMessage(jsonObject: JsonObject): UIMessage {
        val role = MessageRole.valueOf(
            jsonObject["role"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "ASSISTANT"
        )

        // 也许支持其他模态的输出content?
        val content = jsonObject["content"]?.jsonPrimitiveOrNull?.contentOrNull ?: ""
        val reasoning = jsonObject["reasoning_content"]?.jsonPrimitiveOrNull?.contentOrNull
            ?: jsonObject["reasoning"]?.jsonPrimitiveOrNull?.contentOrNull
            ?: jsonObject["content"]?.takeIf { it is JsonArray }?.let { arr ->
                // Mistral接口
                // {"id":"","object":"chat.completion.chunk","created":1772351733,"model":"magistral-medium-2509","choices":[{"index":0,"delta":{"content":[{"type":"thinking","thinking":[{"type":"text","text":"好的"}]}]},"finish_reason":null}]}
                arr.jsonArrayOrNull?.getOrNull(0)?.jsonObject?.get("thinking")?.jsonArrayOrNull?.getOrNull(0)?.jsonObjectOrNull?.get(
                    "text"
                )?.jsonPrimitiveOrNull?.contentOrNull
            }
        val reasoningMetadata = jsonObject["reasoning_details"]?.jsonArrayOrNull?.let {
            OpenRouterReasoningMetadata(reasoningDetails = it).toMetadata()
        }
        val toolCalls = jsonObject["tool_calls"] as? JsonArray ?: JsonArray(emptyList())
        val images = jsonObject["images"] as? JsonArray ?: JsonArray(emptyList())

        return UIMessage(
            role = role,
            parts = buildList {
                if (!reasoning.isNullOrEmpty() || reasoningMetadata != null) {
                    add(
                        UIMessagePart.Reasoning(
                            reasoning = reasoning.orEmpty(),
                            createdAt = Clock.System.now(),
                            finishedAt = null,
                            metadata = reasoningMetadata,
                        )
                    )
                }
                toolCalls.forEach { toolCalls ->
                    val type = toolCalls.jsonObject["type"]?.jsonPrimitive?.contentOrNull
                    if (!type.isNullOrEmpty() && type != "function") error("tool call type not supported: $type")
                    val toolCallId = toolCalls.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                    val toolName =
                        toolCalls.jsonObject["function"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                    val arguments =
                        toolCalls.jsonObject["function"]?.jsonObject?.get("arguments")
                            ?.toToolArgumentString()
                    add(
                        UIMessagePart.Tool(
                            toolCallId = toolCallId ?: "",
                            toolName = toolName ?: "",
                            input = arguments ?: "",
                            output = emptyList()
                        )
                    )
                }
                if (content.isNotEmpty()) add(UIMessagePart.Text(content))
                images.forEach { image ->
                    val imageObject = image.jsonObjectOrNull ?: return@forEach
                    val type = imageObject["type"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    if (type != "image_url") return@forEach
                    val url = imageObject["image_url"]?.jsonObjectOrNull?.get("url")?.jsonPrimitive?.contentOrNull ?: return@forEach
                    require(url.startsWith("data:image")) { "Only data uri is supported" }
                    add(UIMessagePart.Image(url))
                }
            },
            annotations = parseAnnotations(
                jsonArray = jsonObject["annotations"]?.jsonArrayOrNull ?: JsonArray(
                    emptyList()
                )
            ),
        )
    }

    private fun parseAnnotations(jsonArray: JsonArray): List<UIMessageAnnotation> {
        return jsonArray.map { element ->
            val type =
                element.jsonObject["type"]?.jsonPrimitive?.contentOrNull ?: error("type is null")
            when (type) {
                "url_citation" -> {
                    UIMessageAnnotation.UrlCitation(
                        title = element.jsonObject["url_citation"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull
                            ?: "",
                        url = element.jsonObject["url_citation"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                            ?: "",
                    )
                }

                else -> error("unknown annotation type: $type")
            }
        }
    }

    private fun parseTokenUsage(jsonObject: JsonObject?): TokenUsage? {
        if (jsonObject == null) return null
        return TokenUsage(
            promptTokens = jsonObject["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            completionTokens = jsonObject["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            totalTokens = jsonObject["total_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            // 各 provider 汇报缓存命中的字段形状不统一，按方言兜底解析（#1576）：
            // OpenAI 嵌套 -> Moonshot 顶层 cached_tokens -> DeepSeek prompt_cache_hit_tokens
            cachedTokens = jsonObject["prompt_tokens_details"]?.jsonObjectOrNull?.get("cached_tokens")?.jsonPrimitive?.intOrNull
                ?: jsonObject["cached_tokens"]?.jsonPrimitive?.intOrNull
                ?: jsonObject["prompt_cache_hit_tokens"]?.jsonPrimitive?.intOrNull
                ?: 0
        )
    }

    private fun List<UIMessagePart>.isOnlyTextPart(): Boolean {
        val gonnaSend = filter { it is UIMessagePart.Text || it is UIMessagePart.Image }.size
        val texts = filter { it is UIMessagePart.Text }.size
        return gonnaSend == texts && texts == 1
    }
}
