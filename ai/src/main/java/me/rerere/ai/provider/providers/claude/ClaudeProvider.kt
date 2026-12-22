package me.rerere.ai.provider.providers.claude

import kotlinx.coroutines.flow.map
import me.rerere.ai.provider.forProviderScope
import me.rerere.ai.provider.requestSessionScope
import me.rerere.ai.provider.withProviderScope
import me.rerere.ai.provider.supportsNativeToolSearch

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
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
import me.rerere.ai.core.merge
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.ClaudePromptCacheTtl
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.withModernVendorOptions
import me.rerere.ai.provider.messagesAuthentication
import me.rerere.ai.provider.officialChatVendor
import me.rerere.ai.provider.OfficialChatVendor
import me.rerere.ai.provider.isMiniMaxMultimodal
import me.rerere.ai.provider.wireParameters
import me.rerere.ai.provider.withMiniMaxOptions
import me.rerere.ai.provider.supportsFunctionCalling
import me.rerere.ai.provider.withAgnesRequestOptions
import me.rerere.ai.provider.supportsNativeWebSearch
import me.rerere.ai.provider.ModelDiscoveryProtocol
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderRequestDiagnostics
import me.rerere.ai.provider.ProviderRequestOperation
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.parameterModelId
import me.rerere.ai.provider.withHunyuanOptions
import me.rerere.ai.provider.withHunyuanHeaders
import me.rerere.ai.provider.supportsReasoningCapability
import me.rerere.ai.provider.providerRequestFailure
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.contextWindowTokensOrNull
import me.rerere.ai.registry.ModelRegistry
import me.rerere.ai.provider.providers.PartGroup
import me.rerere.ai.provider.providers.groupPartsByToolBoundary
import me.rerere.ai.provider.providers.openai.resolveDeepSeekModelParameterSupport
import me.rerere.ai.provider.providers.openai.isDeepSeekV4OrFlashModel
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.ClaudeReasoningMetadata
import me.rerere.ai.ui.ServerToolMetadata
import me.rerere.ai.ui.ServerToolProtocol
import me.rerere.ai.ui.ServerToolStatus
import me.rerere.ai.ui.StreamChunkHandler
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.handleTextGenerationResult
import me.rerere.ai.ui.metadataAs
import me.rerere.ai.ui.toMetadata
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.configureReferHeaders
import me.rerere.ai.util.encodeBase64
import me.rerere.ai.util.json
import me.rerere.ai.util.mergeCustomBody
import me.rerere.ai.util.parseErrorDetail
import me.rerere.ai.util.toHeaders
import me.rerere.common.http.await
import me.rerere.common.http.awaitAndUse
import me.rerere.common.http.jsonPrimitiveOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import kotlin.time.Clock

private const val TAG = "ClaudeProvider"
private const val MAX_PROVIDER_ERROR_BODY_BYTES = 64L * 1024L
private const val ANTHROPIC_VERSION = "2023-06-01"

internal fun ProviderSetting.Claude.resolvedAnthropicVersion(): String {
    if (runCatching { java.net.URI(baseUrl).host }.getOrNull() != "api.anthropic.com") return ANTHROPIC_VERSION
    val version = apiVersion.trim().ifBlank { ANTHROPIC_VERSION }
    require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(version)) { "Anthropic API 版本需为 YYYY-MM-DD。" }
    return version
}
private const val CLAUDE_PAUSE_TURN = "pause_turn"
private const val MAX_PAUSE_TURN_CONTINUATIONS = 5

internal suspend fun generateClaudeWithPauseTurn(
    messages: List<UIMessage>,
    model: Model,
    maxContinuations: Int = MAX_PAUSE_TURN_CONTINUATIONS,
    request: suspend (List<UIMessage>) -> TextGenerationResult,
): TextGenerationResult {
    require(maxContinuations >= 0) { "maxContinuations must be non-negative" }

    var requestMessages = messages
    var combinedMessage = UIMessage(role = MessageRole.ASSISTANT, parts = emptyList())
    var combinedUsage: TokenUsage? = null
    var nextServerToolBlockIndex = 0

    repeat(maxContinuations + 1) { continuationCount ->
        val rawResult = request(requestMessages)
        val result = rawResult.copy(
            message = rawResult.message.rebaseClaudeServerToolIndexes(nextServerToolBlockIndex),
        )
        result.message.maxClaudeServerToolIndex()?.let { maxIndex ->
            nextServerToolBlockIndex = maxOf(nextServerToolBlockIndex, maxIndex + 1)
        }
        combinedMessage = listOf(combinedMessage)
            .handleTextGenerationResult(result, model)
            .last()
        combinedUsage = combinedUsage.sum(result.usage)

        if (result.finishReason != CLAUDE_PAUSE_TURN || continuationCount == maxContinuations) {
            return result.copy(
                message = combinedMessage.copy(usage = combinedUsage),
                usage = combinedUsage,
            )
        }

        // pause_turn 要求原样回放当前 assistant 响应，不能额外插入 "Continue" user 消息。
        requestMessages = requestMessages.handleTextGenerationResult(result, model)
    }

    error("unreachable")
}

internal fun streamClaudeWithPauseTurn(
    messages: List<UIMessage>,
    model: Model,
    maxContinuations: Int = MAX_PAUSE_TURN_CONTINUATIONS,
    request: (List<UIMessage>) -> Flow<StreamChunk>,
): Flow<StreamChunk> = flow {
    require(maxContinuations >= 0) { "maxContinuations must be non-negative" }

    var requestMessages = messages
    var completedUsage: TokenUsage? = null
    var nextServerToolBlockIndex = 0

    repeat(maxContinuations + 1) { continuationCount ->
        val handler = StreamChunkHandler(model)
        var responseMessages = requestMessages
        var passUsage: TokenUsage? = null
        var finish: StreamChunk.Finish? = null
        val responseIndexOffset = nextServerToolBlockIndex

        request(requestMessages).collect { rawChunk ->
            val chunk = rawChunk.rebaseClaudeServerToolIndexes(responseIndexOffset)
            chunk.maxClaudeServerToolIndex()?.let { maxIndex ->
                nextServerToolBlockIndex = maxOf(nextServerToolBlockIndex, maxIndex + 1)
            }
            responseMessages = handler.handle(responseMessages, chunk)
            when (chunk) {
                is StreamChunk.Usage -> {
                    passUsage = passUsage.merge(chunk.usage)
                    completedUsage.sum(passUsage)?.let { emit(StreamChunk.Usage(it)) }
                }

                is StreamChunk.Finish -> {
                    finish = chunk
                    if (chunk.finishReason != CLAUDE_PAUSE_TURN ||
                        continuationCount == maxContinuations
                    ) {
                        emit(chunk)
                    }
                }

                else -> emit(chunk)
            }
        }

        if (finish?.finishReason != CLAUDE_PAUSE_TURN || continuationCount == maxContinuations) {
            return@flow
        }

        completedUsage = completedUsage.sum(passUsage)
        requestMessages = responseMessages
    }
}

/**
 * Claude content block index 只在单次响应内有效。pause_turn 会把多次响应合并为一个逻辑
 * assistant turn，因此在合并前将后续响应的 server tool index 偏移到同一序号空间。
 */
private fun UIMessage.rebaseClaudeServerToolIndexes(offset: Int): UIMessage = copy(
    parts = parts.map { part ->
        if (part !is UIMessagePart.ServerTool) return@map part
        part.copy(metadata = part.metadata.rebaseClaudeServerToolIndexes(offset))
    },
)

private fun StreamChunk.rebaseClaudeServerToolIndexes(offset: Int): StreamChunk = when (this) {
    is StreamChunk.ServerToolStart -> copy(metadata = metadata.rebaseClaudeServerToolIndexes(offset))
    is StreamChunk.ServerToolEnd -> copy(metadata = metadata.rebaseClaudeServerToolIndexes(offset))
    else -> this
}

private fun JsonObject?.rebaseClaudeServerToolIndexes(offset: Int): JsonObject? {
    if (this == null) return null
    val metadata = runCatching {
        json.decodeFromJsonElement<ServerToolMetadata>(this)
    }.getOrNull()?.takeIf { it.protocol == ServerToolProtocol.ANTHROPIC_MESSAGES }
        ?: return this
    if (metadata.callIndex == null && metadata.resultIndex == null) return this
    return JsonObject(this + metadata.rebaseIndexes(offset).toMetadata())
}

private fun ServerToolMetadata.rebaseIndexes(offset: Int): ServerToolMetadata = copy(
    callIndex = callIndex?.plus(offset),
    resultIndex = resultIndex?.plus(offset),
)

private fun UIMessage.maxClaudeServerToolIndex(): Int? = parts
    .filterIsInstance<UIMessagePart.ServerTool>()
    .mapNotNull { part ->
        part.metadataAs<ServerToolMetadata>()
            ?.takeIf { it.protocol == ServerToolProtocol.ANTHROPIC_MESSAGES }
            ?.maxIndex()
    }
    .maxOrNull()

private fun StreamChunk.maxClaudeServerToolIndex(): Int? {
    val metadata = when (this) {
        is StreamChunk.ServerToolStart -> metadata
        is StreamChunk.ServerToolEnd -> metadata
        else -> null
    } ?: return null
    return runCatching {
        json.decodeFromJsonElement<ServerToolMetadata>(metadata)
    }.getOrNull()?.takeIf { it.protocol == ServerToolProtocol.ANTHROPIC_MESSAGES }?.maxIndex()
}

private fun ServerToolMetadata.maxIndex(): Int? = listOfNotNull(callIndex, resultIndex).maxOrNull()

private fun TokenUsage?.sum(other: TokenUsage?): TokenUsage? {
    if (this == null) return other
    if (other == null) return this
    return TokenUsage(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens,
        cachedTokens = cachedTokens + other.cachedTokens,
        totalTokens = totalTokens + other.totalTokens,
    )
}

class ClaudeProvider(private val client: OkHttpClient, context: Context? = null) : Provider<ProviderSetting.Claude> {
    private val keyRoulette = if (context != null) KeyRoulette.lru(context) else KeyRoulette.default()

    override suspend fun listModels(providerSetting: ProviderSetting.Claude): List<Model> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${providerSetting.baseUrl}/models?limit=1000")
                .messagesAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
                .header("anthropic-version", providerSetting.resolvedAnthropicVersion())
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                error("Failed to get models: ${response.code} ${response.body?.string()}")
            }

            val bodyStr = response.body?.string() ?: ""
            val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
            val data = bodyJson["data"]?.jsonArray ?: return@withContext emptyList()

            data.mapNotNull { modelJson ->
                val modelObj = modelJson.jsonObject
                val id = modelObj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val displayName = modelObj["display_name"]?.jsonPrimitive?.contentOrNull ?: id

                Model(
                    modelId = id,
                    displayName = displayName,
                    type = ModelRegistry.MODEL_TYPE.getData(id),
                    inputModalities = ModelRegistry.MODEL_INPUT_MODALITIES.getData(id),
                    outputModalities = ModelRegistry.MODEL_OUTPUT_MODALITIES.getData(id),
                    abilities = ModelRegistry.MODEL_ABILITIES.getData(id),
                    contextWindowTokens = modelObj.contextWindowTokensOrNull(
                        modelId = id,
                        protocol = ModelDiscoveryProtocol.ANTHROPIC,
                    ),
                )
            }
        }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams
    ): Flow<ImageGenerationItem> {
        error("Claude provider does not support image generation")
    }

    override suspend fun generateText(
        providerSetting: ProviderSetting.Claude,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): TextGenerationResult = withContext(Dispatchers.IO) {
        val scope = providerSetting.requestSessionScope(params.model)
        val result = generateClaudeWithPauseTurn(messages.forProviderScope(scope), params.model) { requestMessages ->
            generateTextOnce(providerSetting, requestMessages, params)
        }
        result.copy(message = result.message.withProviderScope(scope))
    }

    private suspend fun generateTextOnce(
        providerSetting: ProviderSetting.Claude,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult {
        val requestBody = buildMessageRequest(providerSetting, messages, params)
        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/messages")
            .tag(
                ProviderRequestDiagnostics::class.java,
                requestBody.claudeRequestDiagnostics(
                    providerSetting = providerSetting,
                    operation = ProviderRequestOperation.TEXT_GENERATION,
                    hasCustomBody = params.customBody.isNotEmpty(),
                    requestId = params.requestId,
                ),
            )
            .headers(params.customHeaders.toHeaders())
            .post(json.encodeToString(requestBody).toRequestBody("application/json".toMediaType()))
            .messagesAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
            .header("anthropic-version", providerSetting.resolvedAnthropicVersion())
            .configureReferHeaders(providerSetting.baseUrl)
            .withClaudeModelHeaders(providerSetting, requestBody)
            .withHunyuanHeaders(providerSetting.baseUrl, params)
            .build()

        Log.d(TAG, "generateText: model=${params.model.modelId}, messages=${messages.size}")

        val bodyStr = client.newCall(request).awaitAndUse { response ->
            if (!response.isSuccessful) {
                val body = runCatching {
                    response.peekBody(MAX_PROVIDER_ERROR_BODY_BYTES).string()
                }.getOrNull()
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
        val content = bodyJson["content"]?.jsonArray ?: JsonArray(emptyList())
        val stopReason = bodyJson["stop_reason"]?.jsonPrimitive?.contentOrNull ?: "unknown"
        val usage = parseTokenUsage(bodyJson)

        return TextGenerationResult(
            id = id,
            model = model,
            message = parseMessage(content),
            finishReason = stopReason,
            usage = usage
        )
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.Claude,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): Flow<StreamChunk> {
        val scope = providerSetting.requestSessionScope(params.model)
        return streamClaudeWithPauseTurn(messages.forProviderScope(scope), params.model) { requestMessages ->
            streamTextOnce(providerSetting, requestMessages, params)
        }.map { it.withProviderScope(scope) }
    }

    private fun streamTextOnce(
        providerSetting: ProviderSetting.Claude,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = callbackFlow {
        val requestBody = buildMessageRequest(providerSetting, messages, params, stream = true)
        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/messages")
            .tag(
                ProviderRequestDiagnostics::class.java,
                requestBody.claudeRequestDiagnostics(
                    providerSetting = providerSetting,
                    operation = ProviderRequestOperation.STREAM_TEXT,
                    hasCustomBody = params.customBody.isNotEmpty(),
                    requestId = params.requestId,
                ),
            )
            .headers(params.customHeaders.toHeaders())
            .post(json.encodeToString(requestBody).toRequestBody("application/json".toMediaType()))
            .messagesAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
            .header("anthropic-version", providerSetting.resolvedAnthropicVersion())
            .addHeader("Content-Type", "application/json")
            .configureReferHeaders(providerSetting.baseUrl)
            .withClaudeModelHeaders(providerSetting, requestBody)
            .withHunyuanHeaders(providerSetting.baseUrl, params)
            .build()

        Log.d(TAG, "streamText: model=${params.model.modelId}, messages=${messages.size}")

        val decoder = ClaudeStreamDecoder()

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

                Log.e(
                    TAG,
                    "Stream failed: status=${response?.code}, type=${t?.javaClass?.simpleName}",
                )

                val bodyRaw = runCatching {
                    response?.peekBody(MAX_PROVIDER_ERROR_BODY_BYTES)?.string()
                }.getOrNull()
                try {
                    if (!bodyRaw.isNullOrBlank()) {
                        val bodyElement = Json.parseToJsonElement(bodyRaw)
                        detail = bodyElement.parseErrorDetail().message ?: bodyRaw
                    }
                } catch (_: Throwable) {
                    // Network content is captured only by the private, opt-in diagnostic interceptor.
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

        val eventSource = EventSources.createFactory(client)
            .newEventSource(request, listener)

        awaitClose {
            Log.d(TAG, "Closing eventSource")
            eventSource.cancel()
        }
        // trySend 在缓冲满时会静默丢弃 delta，导致回复中间缺字 (#1295)，因此缓冲必须无界
    }.buffer(Channel.UNLIMITED)

    private fun buildMessageRequest(
        providerSetting: ProviderSetting.Claude,
        messages: List<UIMessage>,
        params: TextGenerationParams,
        stream: Boolean = false
    ): JsonObject {
        val parameterModelId = params.model.parameterModelId()
        val support = resolveClaudeModelParameterSupport(parameterModelId)
        val deepSeekSupport = resolveDeepSeekModelParameterSupport(parameterModelId)
        val maxTokens = (params.maxTokens ?: 64_000).coerceAtMost(
            if (deepSeekSupport.available && isDeepSeekV4OrFlashModel(parameterModelId)) 393_216 else Int.MAX_VALUE
        )
        val supportsReasoning = deepSeekSupport.available ||
            params.model.supportsReasoningCapability() ||
            support.supportsAdaptiveThinking || support.supportsManualThinking
        val reasoningEnabled = if (deepSeekSupport.available) {
            params.reasoningLevel.isEnabled
        } else {
            supportsReasoning && (params.reasoningLevel.isEnabled || support.requiresAdaptiveThinking)
        }
        val reasoningEffort = resolveAnthropicReasoningEffort(
            modelId = parameterModelId,
            level = params.reasoningLevel,
        )
        return buildJsonObject {
            put("model", params.model.modelId)
            put(
                "messages",
                buildMessages(messages, providerSetting.promptCaching, providerSetting.promptCacheTtl,
                    officialChatVendor(providerSetting.baseUrl) == OfficialChatVendor.MINIMAX && params.model.isMiniMaxMultimodal())
            )
            put("max_tokens", maxTokens)

            // 顶层 cache_control: 让 Anthropic 自动管理缓存断点
            if (providerSetting.promptCaching) {
                put("cache_control", cacheControlEphemeral(providerSetting.promptCacheTtl))
            }

            if (!reasoningEnabled) {
                params.temperature?.let { temperature ->
                    when {
                        deepSeekSupport.available -> temperature.takeIf { it in 0f..2f }
                        support.supportsSamplingParameters -> temperature.takeIf { it in 0f..1f }
                        else -> null
                    }?.let { put("temperature", it) }
                }
                if (!deepSeekSupport.available && support.supportsSamplingParameters) {
                    params.topP?.takeIf { it in 0f..1f }?.let { put("top_p", it) }
                }
            } else if (deepSeekSupport.available) {
                params.topP?.coerceIn(0.95f, 1f)?.let { put("top_p", it) }
            }

            put("stream", stream)

            // system prompt
            val systemMessage = messages.firstOrNull { it.role == MessageRole.SYSTEM }
            val systemTextParts = systemMessage?.parts?.filterIsInstance<UIMessagePart.Text>().orEmpty()
            if (systemTextParts.isNotEmpty()) {
                put("system", buildJsonArray {
                    systemTextParts.forEachIndexed { index, part ->
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", part.text)
                            if (providerSetting.promptCaching && index == systemTextParts.lastIndex) {
                                put("cache_control", cacheControlEphemeral(providerSetting.promptCacheTtl))
                            }
                        })
                    }
                })
            }

            if (deepSeekSupport.available) {
                put("thinking", buildJsonObject {
                    put("type", if (params.reasoningLevel == ReasoningLevel.OFF) "disabled" else "enabled")
                })
            } else if (supportsReasoning) {
                when (params.reasoningLevel) {
                    ReasoningLevel.OFF -> {
                        if (support.requiresAdaptiveThinking) {
                            put("thinking", buildJsonObject {
                                put("type", "adaptive")
                                params.claudeOptions.thinkingDisplay.apiValue?.let {
                                    put("display", it)
                                }
                            })
                        } else if (support.supportsAdaptiveThinking || support.supportsManualThinking) {
                            put("thinking", buildJsonObject { put("type", "disabled") })
                        }
                    }

                    else -> {
                        if (officialChatVendor(providerSetting.baseUrl) == OfficialChatVendor.MINIMAX) {
                            if (maxTokens > 1_024) {
                                val requestedBudget = if (params.reasoningLevel == ReasoningLevel.AUTO) {
                                    ReasoningLevel.HIGH.budgetTokens
                                } else {
                                    params.reasoningLevel.budgetTokens
                                }
                                put("thinking", buildJsonObject {
                                    put("type", "enabled")
                                    put("budget_tokens", requestedBudget.coerceIn(1_024, maxTokens - 1))
                                })
                            } else {
                                put("thinking", buildJsonObject { put("type", "disabled") })
                            }
                        } else if (support.supportsAdaptiveThinking) {
                            put("thinking", buildJsonObject {
                                put("type", "adaptive")
                                params.claudeOptions.thinkingDisplay.apiValue?.let {
                                    put("display", it)
                                }
                            })
                        } else if (support.supportsManualThinking && maxTokens > 1_024) {
                            val requestedBudget = if (params.reasoningLevel == ReasoningLevel.AUTO) {
                                ReasoningLevel.HIGH.budgetTokens
                            } else {
                                params.reasoningLevel.budgetTokens
                            }
                            put("thinking", buildJsonObject {
                                put("type", "enabled")
                                put("budget_tokens", requestedBudget.coerceIn(1_024, maxTokens - 1))
                                params.claudeOptions.thinkingDisplay.apiValue?.let {
                                    put("display", it)
                                }
                            })
                        }
                    }
                }
            }

            // 处理工具
            val useFunctionTools =
                (params.model.supportsFunctionCalling() || deepSeekSupport.available) &&
                    params.tools.isNotEmpty()
            val useNativeToolSearch = useFunctionTools &&
                supportsNativeToolSearch(providerSetting, params.model) && params.tools.any { it.deferLoading }
            val toolDefinitions = buildList {
                if (useFunctionTools) {
                    if (useNativeToolSearch) {
                        add(buildJsonObject {
                            put("type", "tool_search_tool_bm25_20251119")
                            put("name", "tool_search_tool_bm25")
                        })
                    }
                    params.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("input_schema", tool.wireParameters())
                            if (useNativeToolSearch && tool.deferLoading) put("defer_loading", true)
                        })
                    }
                }
                params.model.tools.filter { it != BuiltInTools.Search || params.model.supportsNativeWebSearch(providerSetting) }.forEach { builtInTool ->
                    when (builtInTool) {
                        BuiltInTools.Search -> add(buildJsonObject {
                            put("type", "web_search_20250305")
                            put("name", "web_search")
                        })
                        BuiltInTools.UrlContext,
                        BuiltInTools.ImageGeneration,
                            -> Unit
                    }
                }
            }
            if (toolDefinitions.isNotEmpty()) {
                val promptCacheIndex = if (providerSetting.promptCaching) {
                    toolDefinitions.indexOfLast { definition ->
                        definition["defer_loading"]?.jsonPrimitive?.contentOrNull != "true" &&
                            definition["type"]?.jsonPrimitive?.contentOrNull != "tool_search_tool_bm25_20251119"
                    }
                } else -1
                putJsonArray("tools") {
                    toolDefinitions.forEachIndexed { index, definition ->
                        if (index == promptCacheIndex) {
                            add(JsonObject(
                                definition + mapOf(
                                    "cache_control" to cacheControlEphemeral(providerSetting.promptCacheTtl)
                                )
                            ))
                        } else {
                            add(definition)
                        }
                    }
                }
            }

            applyClaudeRequestOptions(
                params = params,
                support = support,
                hasTools = toolDefinitions.isNotEmpty(),
                reasoningEnabled = reasoningEnabled,
                reasoningEffort = reasoningEffort,
            )
            applyDeepSeekAnthropicRequestOptions(
                params = params,
                support = deepSeekSupport,
                hasTools = toolDefinitions.isNotEmpty(),
            )
        }.mergeCustomBody(params.customBody).withModernVendorOptions(params, "anthropic").withMiniMaxOptions(params, "anthropic")
            .withAgnesRequestOptions(params, "messages")
            .withCurrentClaudeOptions(params, providerSetting.baseUrl).withOfficialMessagesContract(providerSetting, params)
            .withHunyuanOptions(params, providerSetting.baseUrl, "anthropic")
    }

    private fun cacheControlEphemeral(promptCacheTtl: ClaudePromptCacheTtl) = buildJsonObject {
        put("type", "ephemeral")
        promptCacheTtl.apiValue?.let { put("ttl", it) }
    }

    private fun buildMessages(
        messages: List<UIMessage>,
        promptCaching: Boolean,
        promptCacheTtl: ClaudePromptCacheTtl
    ) = buildMessages(messages, promptCaching, promptCacheTtl, false)

    private fun buildMessages(
        messages: List<UIMessage>,
        promptCaching: Boolean,
        promptCacheTtl: ClaudePromptCacheTtl,
        miniMaxVideo: Boolean,
    ) = buildJsonArray {
        messages
            .filter { it.isValidToUpload() && it.role != MessageRole.SYSTEM }
            .forEach { message ->
                if (message.role == MessageRole.ASSISTANT) {
                    addAssistantMessage(message)
                } else {
                    addUserMessage(message, miniMaxVideo)
                }
            }
    }.let { messagesArray ->
        if (!promptCaching) return@let messagesArray
        insertMessagesCacheControl(messagesArray, promptCacheTtl)
    }

    /**
     * 在倒数第二条非 tool_result 的 user message 的最后一个 content block 上插入 cache_control
     */
    private fun insertMessagesCacheControl(
        messages: JsonArray,
        promptCacheTtl: ClaudePromptCacheTtl
    ): JsonArray {
        // 找出所有非 tool_result 的 user message 的索引
        val realUserIndices = messages.mapIndexedNotNull { index, msg ->
            val obj = msg.jsonObject
            if (obj["role"]?.jsonPrimitive?.contentOrNull == "user") {
                val content = obj["content"]?.jsonArray
                val isToolResult = content?.any {
                    it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "tool_result"
                } == true
                if (!isToolResult) index else null
            } else null
        }

        // 取倒数第二条
        val targetIndex = if (realUserIndices.size >= 2) {
            realUserIndices[realUserIndices.size - 2]
        } else return messages

        // 在目标 message 的最后一个 content block 上添加 cache_control
        return JsonArray(messages.mapIndexed { index, msg ->
            if (index == targetIndex) {
                val obj = msg.jsonObject
                val content = obj["content"]?.jsonArray ?: return@mapIndexed msg
                val newContent = JsonArray(content.mapIndexed { contentIndex, block ->
                    if (contentIndex == content.lastIndex) {
                        JsonObject(
                            block.jsonObject + mapOf("cache_control" to cacheControlEphemeral(promptCacheTtl))
                        )
                    } else block
                })
                JsonObject(obj + mapOf("content" to newContent))
            } else msg
        })
    }

    private fun JsonArrayBuilder.addAssistantMessage(message: UIMessage) {
        val groups = groupPartsByToolBoundary(message.parts)
        val contentBuffer = mutableListOf<JsonObject>()

        for (group in groups) {
            when (group) {
                is PartGroup.Content -> {
                    group.parts.toContentBlocks().forEach { contentBuffer.add(it) }
                }

                is PartGroup.Tools -> {
                    // 添加 tool_use 到内容缓冲
                    group.tools.forEach { contentBuffer.add(it.toToolUseBlock()) }

                    // 输出 assistant 消息
                    add(buildJsonObject {
                        put("role", "assistant")
                        putJsonArray("content") { contentBuffer.forEach { add(it) } }
                    })
                    contentBuffer.clear()

                    // 紧跟 tool_result
                    add(buildJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            group.tools.forEach { add(it.toToolResultBlock()) }
                        }
                    })
                }
            }
        }

        // 输出剩余内容
        if (contentBuffer.isNotEmpty()) {
            add(buildJsonObject {
                put("role", "assistant")
                putJsonArray("content") { contentBuffer.forEach { add(it) } }
            })
        }
    }

    private fun JsonArrayBuilder.addUserMessage(message: UIMessage, miniMaxVideo: Boolean) {
        add(buildJsonObject {
            put("role", message.role.name.lowercase())
            putJsonArray("content") {
                message.parts.flatMap { it.toContentBlocks(miniMaxVideo) }.forEach { add(it) }
            }
        })
    }

    private fun UIMessagePart.toContentBlocks(miniMaxVideo: Boolean = false): List<JsonObject> = when (this) {
        is UIMessagePart.ServerTool -> serverToolContentBlocks()
        is UIMessagePart.Video -> if (miniMaxVideo) listOf(buildJsonObject {
            put("type", "video")
            put("source", if (url.startsWith("https://") || url.startsWith("http://") || url.startsWith("mm_file://")) {
                buildJsonObject { put("type", "url"); put("url", url) }
            } else {
                val encoded = if (url.startsWith("data:")) {
                    me.rerere.ai.util.EncodedVideo(url.substringAfter(','), url.substringAfter("data:").substringBefore(';'))
                } else encodeBase64(false).getOrThrow()
                buildJsonObject { put("type", "base64"); put("media_type", encoded.mimeType); put("data", encoded.base64) }
            })
        }) else emptyList()
        else -> listOfNotNull(toContentBlock())
    }

    /**
     * 解析后 server tool 的 call/result 会合并到同一个 part。回放连续 server tool 时
     * 按原始 content block index 还原顺序；旧消息没有 index 时回退为先 calls、后 results。
     */
    private fun List<UIMessagePart>.toContentBlocks(): List<JsonObject> = buildList {
        val serverTools = mutableListOf<UIMessagePart.ServerTool>()

        fun flushServerTools() {
            val calls = mutableListOf<Pair<JsonObject, Int?>>()
            val results = mutableListOf<Pair<JsonObject, Int?>>()
            serverTools.forEach { tool ->
                val blocks = tool.serverToolContentBlocks()
                val metadata = tool.metadataAs<ServerToolMetadata>()
                blocks.firstOrNull()?.let { calls.add(it to metadata?.callIndex) }
                blocks.getOrNull(1)?.let { results.add(it to metadata?.resultIndex) }
            }
            val blocks = calls + results
            val orderedBlocks = if (blocks.all { it.second != null }) {
                blocks.sortedBy { it.second }
            } else {
                blocks
            }
            orderedBlocks.forEach { add(it.first) }
            serverTools.clear()
        }

        for (part in this@toContentBlocks) {
            if (part is UIMessagePart.ServerTool) {
                serverTools.add(part)
            } else {
                flushServerTools()
                addAll(part.toContentBlocks())
            }
        }
        flushServerTools()
    }

    private fun UIMessagePart.ServerTool.serverToolContentBlocks(): List<JsonObject> {
        val metadata = metadataAs<ServerToolMetadata>()
        val protocol = metadata?.protocol
        if (protocol != null && protocol != ServerToolProtocol.ANTHROPIC_MESSAGES) return emptyList()

        return buildList {
            val rawCall = metadata?.call.takeIf { protocol == ServerToolProtocol.ANTHROPIC_MESSAGES }
            add(rawCall?.let {
                if (input == null) it else JsonObject(it + mapOf("input" to input))
            } ?: buildJsonObject {
                    put("type", "server_tool_use")
                    put("id", toolCallId)
                    put("name", toolName)
                    input?.let { put("input", it) }
                })
            val rawResult = metadata?.result.takeIf { protocol == ServerToolProtocol.ANTHROPIC_MESSAGES }
            if (isFinished && (output != null || rawResult != null)) {
                add(rawResult ?: buildJsonObject {
                    put("type", "${toolName}_tool_result")
                    put("tool_use_id", toolCallId)
                    output?.let { put("content", it) }
                })
            }
        }
    }

    private fun UIMessagePart.toContentBlock(): JsonObject? = when (this) {
        is UIMessagePart.Text -> buildJsonObject {
            put("type", "text")
            put("text", text)
        }

        is UIMessagePart.Image -> buildJsonObject {
            put("type", "image")
            put("source", if (url.startsWith("http://") || url.startsWith("https://")) {
                buildJsonObject { put("type", "url"); put("url", url) }
            } else {
                val encoded = encodeBase64(withPrefix = false).getOrThrow()
                buildJsonObject {
                    put("type", "base64")
                    put("media_type", encoded.mimeType)
                    put("data", encoded.base64)
                }
            })
        }

        is UIMessagePart.Reasoning -> buildJsonObject {
            put("type", "thinking")
            put("thinking", reasoning)
            metadataAs<ClaudeReasoningMetadata>()?.signature?.let { put("signature", it) }
        }

        else -> null
    }

    private fun UIMessagePart.Tool.toToolUseBlock() = buildJsonObject {
        put("type", "tool_use")
        put("id", toolCallId)
        put("name", toolName)
        // Anthropic requires tool_use.input to be a JSON object. Invalid or legacy persisted
        // arguments are left for the common executor to report, but history replay must remain
        // a valid Messages request.
        put("input", inputAsJson() as? JsonObject ?: JsonObject(emptyMap()))
    }

    private fun UIMessagePart.Tool.toToolResultBlock() = buildJsonObject {
        put("type", "tool_result")
        put("tool_use_id", toolCallId)
        if (output.any { it is UIMessagePart.Text && it.text.isToolErrorJson() }) {
            put("is_error", true)
        }
        putJsonArray("content") {
            output.mapNotNull { it.toContentBlock() }.forEach { add(it) }
        }
    }

    private fun String.isToolErrorJson(): Boolean = runCatching {
        json.parseToJsonElement(this).jsonObject.containsKey("error")
    }.getOrDefault(false)

    internal fun parseMessage(content: JsonArray): UIMessage {
        val parts = mutableListOf<UIMessagePart>()
        val serverToolIndexes = mutableMapOf<String, Int>()

        content.forEachIndexed { blockIndex, contentBlock ->
            val block = contentBlock.jsonObject
            val type = block["type"]?.jsonPrimitive?.contentOrNull

            when (type) {
                "text", "text_delta" -> {
                    val text = block["text"]?.jsonPrimitive?.contentOrNull ?: ""
                    if (text.isNotEmpty()) {
                        parts.add(UIMessagePart.Text(text))
                    }
                }

                "thinking", "thinking_delta", "signature_delta" -> {
                    val thinking = block["thinking"]?.jsonPrimitive?.contentOrNull ?: ""
                    val signature = block["signature"]?.jsonPrimitive?.contentOrNull
                    if (thinking.isNotEmpty() || signature != null) {
                        val reasoning = UIMessagePart.Reasoning(
                            reasoning = thinking,
                            createdAt = Clock.System.now(),
                            finishedAt = null
                        )
                        if (signature != null) {
                            reasoning.metadata = ClaudeReasoningMetadata(signature = signature).toMetadata()
                        }
                        parts.add(reasoning)
                    }
                }

                "redacted_thinking" -> {
                    Log.d(TAG, "Received redacted thinking block")
                }

                "tool_use" -> {
                    val id = block["id"]?.jsonPrimitive?.contentOrNull ?: ""
                    val name = block["name"]?.jsonPrimitive?.contentOrNull ?: ""
                    // Keep malformed/non-object input visible to the common tool argument
                    // validator. Silently replacing it with {} can execute a command with
                    // unintended defaults and hides protocol errors from the model.
                    val input = block["input"]
                    parts.add(
                        UIMessagePart.Tool(
                            toolCallId = id,
                            toolName = name,
                            input = when (input) {
                                null -> ""
                                JsonNull -> "null"
                                else -> input.toString()
                            },
                            output = emptyList()
                        )
                    )
                }

                else -> if (type.isClaudeServerToolUseType()) {
                    val id = block["id"]?.jsonPrimitive?.contentOrNull ?: ""
                    serverToolIndexes[id] = parts.size
                    parts.add(
                        UIMessagePart.ServerTool(
                            toolCallId = id,
                            toolName = block["name"]?.jsonPrimitive?.contentOrNull ?: "",
                            input = block["input"],
                            status = ServerToolStatus.IN_PROGRESS,
                            metadata = ServerToolMetadata(
                                protocol = ServerToolProtocol.ANTHROPIC_MESSAGES,
                                call = block,
                                callIndex = blockIndex,
                            ).toMetadata(),
                        )
                    )
                } else if (type == "input_json_delta") {
                    val input = block["partial_json"]?.jsonPrimitive?.contentOrNull
                    parts.add(
                        UIMessagePart.Tool(
                            toolCallId = "",
                            toolName = "",
                            input = input ?: "",
                            output = emptyList()
                        )
                    )
                } else if (type.isClaudeServerToolResultType()) {
                    val id = block["tool_use_id"]?.jsonPrimitive?.contentOrNull ?: ""
                    val output = block["content"]
                    val status = if (output.isClaudeServerToolError()) {
                        ServerToolStatus.FAILED
                    } else {
                        ServerToolStatus.COMPLETED
                    }
                    val index = serverToolIndexes[id]
                    if (index == null || parts.getOrNull(index) !is UIMessagePart.ServerTool) {
                        parts.add(UIMessagePart.ServerTool(
                            toolCallId = id,
                            toolName = type?.removeSuffix("_tool_result") ?: "",
                            output = output,
                            status = status,
                            metadata = ServerToolMetadata(
                                protocol = ServerToolProtocol.ANTHROPIC_MESSAGES,
                                result = block,
                                resultIndex = blockIndex,
                            ).toMetadata(),
                        ))
                    } else {
                        val tool = parts[index] as UIMessagePart.ServerTool
                        parts[index] = tool.copy(
                            output = output,
                            status = status,
                            metadata = ServerToolMetadata(
                                protocol = ServerToolProtocol.ANTHROPIC_MESSAGES,
                                call = tool.metadataAs<ServerToolMetadata>()?.call,
                                callIndex = tool.metadataAs<ServerToolMetadata>()?.callIndex,
                                result = block,
                                resultIndex = blockIndex,
                            ).toMetadata(),
                        )
                    }
                }
            }
        }

        return UIMessage(
            role = MessageRole.ASSISTANT,
            parts = parts
        )
    }

    private fun parseTokenUsage(bodyJson: JsonObject?): TokenUsage? {
        if (bodyJson == null) return null

        // 回退到标准 usage 字段
        val usageJson = bodyJson["usage"]?.jsonObject
            ?: bodyJson["message"]?.jsonObject?.get("usage")?.jsonObject
            ?: return null
        val inputTokens = usageJson["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0
        val cachedInputTokens = usageJson["cache_read_input_tokens"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val cachedCreationTokens = usageJson["cache_creation_input_tokens"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val completionTokens = usageJson["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0
        val promptTokens = inputTokens + cachedInputTokens + cachedCreationTokens
        return TokenUsage(
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            totalTokens = promptTokens + completionTokens,
            cachedTokens = cachedInputTokens,
        )
    }
}

internal fun String?.isClaudeServerToolResultType(): Boolean =
    this != null && this != "tool_result" && endsWith("_tool_result")

internal fun String?.isClaudeServerToolUseType(): Boolean =
    this == "server_tool_use" || (this != null && this != "tool_use" && endsWith("_tool_use"))

internal fun JsonElement?.isClaudeServerToolError(): Boolean {
    val content = this as? JsonObject ?: return false
    return content["type"]?.jsonPrimitive?.contentOrNull?.endsWith("_error") == true
}
