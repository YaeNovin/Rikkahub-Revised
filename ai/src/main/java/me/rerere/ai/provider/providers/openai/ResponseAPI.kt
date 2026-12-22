package me.rerere.ai.provider.providers.openai

import android.util.Log
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArrayBuilder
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
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.resolveMediaInputSupport
import me.rerere.ai.provider.RESPONSES_MEDIA_MAX_REQUEST_BYTES
import me.rerere.ai.provider.withModernVendorOptions
import me.rerere.ai.provider.openAIAuthentication
import me.rerere.ai.provider.withMiniMaxOptions
import me.rerere.ai.provider.responsesUrl
import me.rerere.ai.provider.wireParameters
import me.rerere.ai.provider.officialChatVendor
import me.rerere.ai.provider.OfficialChatVendor
import me.rerere.ai.provider.supportsFunctionCalling
import me.rerere.ai.provider.withAgnesRequestOptions
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelParameterFamily
import me.rerere.ai.provider.ProviderRequestDiagnostics
import me.rerere.ai.provider.ProviderRequestOperation
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.supportsNativeToolSearch
import me.rerere.ai.provider.providerRequestFailure
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.inferParameterFamily
import me.rerere.ai.provider.parameterModelId
import me.rerere.ai.provider.resolveReasoningLevelSupport
import me.rerere.ai.provider.supportsReasoningCapability
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.provider.providers.PartGroup
import me.rerere.ai.provider.providers.groupPartsByToolBoundary
import me.rerere.ai.registry.ModelRegistry
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.OpenAIReasoningMetadata
import me.rerere.ai.ui.ReasoningType
import me.rerere.ai.ui.ServerToolMetadata
import me.rerere.ai.ui.ServerToolProtocol
import me.rerere.ai.ui.ServerToolStatus
import me.rerere.ai.ui.UIMessage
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
import me.rerere.common.http.jsonObjectOrNull
import me.rerere.common.http.jsonPrimitiveOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import kotlin.time.Clock

private const val TAG = "ResponseAPI"
internal const val RESPONSE_TOOL_NAMESPACE_METADATA_KEY = "openai_response_tool_namespace"

class ResponseAPI(
    private val client: OkHttpClient,
    private val keyRoulette: KeyRoulette = KeyRoulette.default()
) : OpenAIImpl {
    override suspend fun generateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): TextGenerationResult {
        val (requestBody, payload) = prepareRequest(
            providerSetting = providerSetting,
            messages = messages,
            params = params,
            stream = false,
        )
        val request = Request.Builder()
            .url(providerSetting.responsesUrl())
            .tag(
                ProviderRequestDiagnostics::class.java,
                requestBody.openAIRequestDiagnostics(
                    providerSetting = providerSetting,
                    operation = ProviderRequestOperation.TEXT_GENERATION,
                    api = "responses",
                    requestId = params.requestId,
                    toolContextRecovery = params.toolContextRecovery,
                ),
            )
            .headers(params.customHeaders.toHeaders())
            .post(payload)
            .openAIAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
            .addHeader("Content-Type", "application/json")
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        // Network content is captured only by the private, opt-in diagnostic interceptor.

        val bodyStr = client.newCall(request).awaitAndUse { response ->
            if (!response.isSuccessful) {
                val body = response.body.string()
                throw providerRequestFailure(
                    response = response,
                    cause = null,
                    detail = "Failed to get response: ${response.code} $body",
                )
            }
            response.body?.string() ?: ""
        }
        // Network content is captured only by the private, opt-in diagnostic interceptor.
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
        val output = parseResponseOutput(bodyJson)

        return output
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): Flow<StreamChunk> = callbackFlow {
        val (requestBody, payload) = prepareRequest(
            providerSetting = providerSetting,
            messages = messages,
            params = params,
            stream = true,
        )
        val request = Request.Builder()
            .url(providerSetting.responsesUrl())
            .tag(
                ProviderRequestDiagnostics::class.java,
                requestBody.openAIRequestDiagnostics(
                    providerSetting = providerSetting,
                    operation = ProviderRequestOperation.STREAM_TEXT,
                    api = "responses",
                    requestId = params.requestId,
                    toolContextRecovery = params.toolContextRecovery,
                ),
            )
            .headers(params.customHeaders.toHeaders())
            .post(payload)
            .openAIAuthentication(providerSetting.baseUrl, keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString()))
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        // Network content is captured only by the private, opt-in diagnostic interceptor.

        val decoder = ResponseApiStreamDecoder()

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

        val eventSource = EventSources.createFactory(client)
            .newEventSource(request, listener)

        awaitClose {
            // Raw network content is not written to stdout.
            eventSource.cancel()
        }
        // trySend 在缓冲满时会静默丢弃 delta，导致回复中间缺字 (#1295)，因此缓冲必须无界
    }.buffer(Channel.UNLIMITED)

    private suspend fun prepareRequest(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
        stream: Boolean,
    ): Pair<JsonObject, RequestBody> = withContext(Dispatchers.IO) {
        val context = currentCoroutineContext()
        val body = buildRequestBody(providerSetting, messages, params, stream) { context.ensureActive() }
        context.ensureActive()
        val bytes = json.encodeToString(body).toByteArray(Charsets.UTF_8)
        if (messages.any { message -> message.parts.any { it is UIMessagePart.Audio || it is UIMessagePart.Video } }) {
            require(bytes.size <= RESPONSES_MEDIA_MAX_REQUEST_BYTES) {
                "包含音视频的 Responses 请求超过 20 MiB（包括 Base64、文字及图片），请减少附件或上下文。"
            }
        }
        context.ensureActive()
        body to bytes.toRequestBody("application/json".toMediaType())
    }

    internal fun buildRequestBody(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
        stream: Boolean,
        checkCancelled: () -> Unit = {},
    ): JsonObject {
        val host = providerSetting.baseUrl.toHttpUrl().host
        val capabilities = resolveResponseProviderCapabilities(host)
        val parameterModelId = params.model.parameterModelId()
        require(!(isAlibabaModelStudioHost(host) && messages.any { message -> message.parts.any { it is UIMessagePart.Video || it is UIMessagePart.Audio } })) {
            "百炼 Responses API 暂不支持视频或音频输入，请切换为 Chat Completions。"
        }
        val mediaParts = prepareResponsesMedia(
            messages, resolveMediaInputSupport(params.model, providerSetting,
                providerSetting.gatewayType.takeUnless { it == me.rerere.ai.provider.GatewayType.AUTO }), checkCancelled,
        )
        val modelSupport = resolveOpenAIModelParameterSupport(parameterModelId)
        val parameterFamily = params.model.inferParameterFamily() ?: ModelParameterFamily.OPENAI
        val grokSupport = resolveGrokModelParameterSupport(parameterModelId)
        val deepSeekSupport = resolveDeepSeekModelParameterSupport(parameterModelId)
        val useFunctionTools =
                (params.model.supportsFunctionCalling() || deepSeekSupport.available) &&
                params.tools.isNotEmpty()
        val useNativeToolSearch = useFunctionTools &&
            supportsNativeToolSearch(providerSetting, params.model) && params.tools.any { it.deferLoading }
        val hasAnyTools = useFunctionTools || params.model.tools.isNotEmpty()
        val toolCount = (if (useFunctionTools) params.tools.size else 0) + params.model.tools.size
        return buildJsonObject {
            put("model", params.model.modelId)
            put("stream", stream)
            put("store", false)

            if (isModelAllowTemperature(params)) {
                if (params.temperature != null) put("temperature", params.temperature)
            }
            params.topP?.let { topP ->
                when {
                    deepSeekSupport.available && params.reasoningLevel.isEnabled ->
                        put("top_p", topP.coerceIn(0.95f, 1f))
                    deepSeekSupport.available -> Unit
                    isModelAllowTemperature(params) -> put("top_p", topP)
                }
            }
            params.deepSeekMaxOutputTokens()?.let { put("max_output_tokens", it) }

            if (modelSupport.available || parameterFamily == ModelParameterFamily.OPENAI) {
                params.openAIOptions.verbosity.apiValue
                    ?.takeIf { modelSupport.supportsVerbosity }
                    ?.let { verbosity ->
                        put("text", buildJsonObject { put("verbosity", verbosity) })
                    }
                params.openAIOptions.serviceTier.apiValue
                    ?.takeIf {
                        it != "ultrafast" ||
                            (isUltrafastOpenAIHost(host) && modelSupport.supportsUltrafast)
                    }
                    ?.let { put("service_tier", it) }
                if (hasAnyTools) {
                    if (!deepSeekSupport.available) {
                        params.openAIOptions.parallelToolCalls.apiValue?.let {
                            put("parallel_tool_calls", it)
                        }
                    }
                    params.openAIOptions.toolChoice.apiValue?.let { put("tool_choice", it) }
                }
                if (params.model.tools.isNotEmpty() && !deepSeekSupport.available) {
                    params.openAIOptions.maxToolCalls
                        ?.takeIf { it > 0 }
                        ?.let { put("max_tool_calls", it) }
                }
            }
            applyGrokResponseOptions(params = params, hasAnyTools = hasAnyTools)
            applyQwenResponseOptions(params = params, toolCount = toolCount)
            applyDeepSeekResponseOptions(params = params, hasAnyTools = hasAnyTools)

            // system instructions
            val developerPrefix = isOfficialOpenAIHost(host) &&
                Regex("^gpt-6[.-]2(?:[.-]|$)").containsMatchIn(parameterModelId.lowercase())
            if (!developerPrefix && messages.any { it.role == MessageRole.SYSTEM }) {
                val parts = messages.first { it.role == MessageRole.SYSTEM }.parts
                put(
                    "instructions",
                    parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text })
            }

            // messages
            put("input", buildJsonArray {
                if (developerPrefix) messages.filter { it.role == MessageRole.SYSTEM }.forEach { message ->
                    add(buildJsonObject {
                        put("role", "developer")
                        put("content", message.toText())
                    })
                }
                buildMessages(messages, params.deepSeekImageDetail(), mediaParts).forEach(::add)
            })

            // reasoning
            if (params.model.supportsReasoningCapability()) {
                val level = resolveReasoningLevelSupport(params.model, providerSetting)
                    .coerce(params.reasoningLevel)
                put("reasoning", buildJsonObject {
                    if (capabilities.supportsReasoningSummary) {
                        val summary = if (modelSupport.available) {
                            params.openAIOptions.reasoningSummary.apiValue
                        } else {
                            "auto"
                        }
                        summary?.let { put("summary", it) }
                    }
                    val effort = when {
                        grokSupport.available -> grokSupport.reasoningEffort(level)
                        deepSeekSupport.available -> deepSeekSupport.reasoningEffort(level)
                        else -> level.effort.takeUnless { level == ReasoningLevel.AUTO }
                    }
                    effort?.let { put("effort", it) }
                    if (isOfficialOpenAIHost(host) && modelSupport.supportsReasoningContext) {
                        params.openAIOptions.reasoningContext.apiValue?.let { put("context", it) }
                    }
                    if (isOfficialOpenAIHost(host) && modelSupport.supportsReasoningMode) {
                        params.openAIOptions.reasoningMode.apiValue?.let { put("mode", it) }
                    }
                })
                if (capabilities.supportEncryptedContent) {
                    put("include", buildJsonArray {
                        add("reasoning.encrypted_content")
                    })
                }
            }

            // tools
            // Response API 的 tools 是扁平数组, 函数工具和内置工具可以共存, 必须写在同一个 key 下,
            // 否则后写入的会覆盖前者
            if (hasAnyTools) {
                putJsonArray("tools") {
                    if (useFunctionTools) {
                        val eagerTools = if (useNativeToolSearch) params.tools.filterNot { it.deferLoading } else params.tools
                        val deferredTools = params.tools.filter { useNativeToolSearch && it.deferLoading }
                        eagerTools.forEach { tool -> add(tool.toResponsesFunction()) }
                        if (deferredTools.isNotEmpty()) {
                            add(buildJsonObject {
                                put("type", "namespace")
                                put("name", "rikkahub")
                                put("description", "RikkaHub app tools for image generation, rendering, entertainment, workspace, knowledge, and other assistant features. Search this namespace when a task needs one of these capabilities.")
                                putJsonArray("tools") {
                                    deferredTools.forEach { tool ->
                                        add(tool.toResponsesFunction().let { function ->
                                            JsonObject(function + ("defer_loading" to JsonPrimitive(true)))
                                        })
                                    }
                                }
                            })
                            add(buildJsonObject { put("type", "tool_search") })
                        }
                    }
                    // built-in tools
                    params.model.tools.forEach { builtInTool ->
                        when (builtInTool) {
                            BuiltInTools.Search -> {
                                add(buildJsonObject {
                                    put("type", "web_search")
                                })
                            }

                            BuiltInTools.UrlContext -> {} // not supported

                            BuiltInTools.ImageGeneration -> {
                                add(buildJsonObject {
                                    put("type", "image_generation")
                                    put("model", "gpt-image-2")
                                })
                            }
                        }
                    }
                }
            }
        }.mergeCustomBody(params.customBody).withAgnesRequestOptions(params, "responses").withModernVendorOptions(params, "responses")
            .withMiniMaxOptions(params, "responses")
            .withNewOfficialModelOptions(params, host, responses = true)
            .withOfficialChatContract(providerSetting, params, responses = true)
            .withNewOfficialModelOptions(params, host, responses = true)
            .withCompatibleCurrentClaudeOptions(params, responses = true)
            .withCompatibleGemini4ResponsesOptions(params)
    }

    private fun me.rerere.ai.core.Tool.toResponsesFunction(): JsonObject = buildJsonObject {
        put("type", "function")
        put("name", name)
        put("description", description)
        // ask_user has type-specific optional fields. Do not normalize
        // every field to required (including hidden question parameters).
        put("strict", false)
        put("parameters", wireParameters())
    }

    internal fun buildMessages(
        messages: List<UIMessage>,
        deepSeekImageDetail: String? = null,
        mediaParts: Map<UIMessagePart, JsonObject> = emptyMap(),
    ) = buildJsonArray {
        messages
            .filter { message ->
                message.role != MessageRole.SYSTEM && (
                    message.isValidToUpload() || message.parts.any { part ->
                        part is UIMessagePart.Reasoning &&
                            part.metadataAs<OpenAIReasoningMetadata>()?.encryptedContent != null
                    }
                )
            }
            .forEach { message ->
                if (message.role == MessageRole.ASSISTANT) {
                    addAssistantItems(message, deepSeekImageDetail)
                } else {
                    addUserItems(message, deepSeekImageDetail, mediaParts)
                }
            }
    }

    private fun JsonArrayBuilder.addAssistantItems(
        message: UIMessage,
        deepSeekImageDetail: String?,
    ) {
        val groups = groupPartsByToolBoundary(message.parts)
        val contentBuffer = mutableListOf<UIMessagePart>()
        val serverToolBuffer = mutableListOf<UIMessagePart.ServerTool>()

        fun flushServerTools() {
            if (serverToolBuffer.isEmpty()) return
            val blocks = serverToolBuffer.flatMap { it.openAIHistoryBlocks() }
            val orderedBlocks = if (blocks.isNotEmpty() && blocks.all { it.second != null }) {
                blocks.sortedBy { it.second }
            } else {
                blocks
            }
            orderedBlocks.forEach { add(it.first) }
            serverToolBuffer.clear()
        }

        for (group in groups) {
            when (group) {
                is PartGroup.Content -> {
                    val emittedReasoningIds = mutableSetOf<String>()
                    group.parts.forEach { part ->
                        when (part) {
                            is UIMessagePart.Reasoning -> {
                                flushServerTools()
                                val reasoningMetadata = part.metadataAs<OpenAIReasoningMetadata>()
                                val reasoningId = reasoningMetadata?.reasoningId
                                if (reasoningId != null && !emittedReasoningIds.add(reasoningId)) {
                                    return@forEach
                                }
                                // 先输出累积的文本/图片内容
                                if (contentBuffer.isNotEmpty()) {
                                    addContentItem(MessageRole.ASSISTANT, contentBuffer, deepSeekImageDetail)
                                    contentBuffer.clear()
                                }
                                // 输出 reasoning item
                                val reasoningParts = if (reasoningId == null) {
                                    listOf(part)
                                } else {
                                    group.parts.filterIsInstance<UIMessagePart.Reasoning>().filter {
                                        it.metadataAs<OpenAIReasoningMetadata>()?.reasoningId == reasoningId
                                    }
                                }
                                add(buildJsonObject {
                                    put("type", "reasoning")
                                    reasoningId?.let { put("id", it) }
                                    put("summary", buildJsonArray {
                                        reasoningParts
                                            .filter { it.reasoningType == ReasoningType.SUMMARY_TEXT }
                                            .filter { it.reasoning.isNotEmpty() }
                                            .forEach {
                                                add(buildJsonObject {
                                                    put("type", "summary_text")
                                                    put("text", it.reasoning)
                                                })
                                            }
                                    })
                                    val content = reasoningParts
                                        .filter { it.reasoningType == ReasoningType.REASONING_TEXT }
                                        .filter { it.reasoning.isNotEmpty() }
                                    if (reasoningMetadata?.encryptedContent == null && content.isNotEmpty()) {
                                        put("content", buildJsonArray {
                                            content.forEach {
                                                add(buildJsonObject {
                                                    put("type", "reasoning_text")
                                                    put("text", it.reasoning)
                                                })
                                            }
                                        })
                                    }
                                    reasoningMetadata?.encryptedContent?.let {
                                        put("encrypted_content", it)
                                    }
                                })
                            }

                            is UIMessagePart.Image -> {
                                flushServerTools()
                                if (contentBuffer.isNotEmpty()) {
                                    addContentItem(MessageRole.ASSISTANT, contentBuffer, deepSeekImageDetail)
                                    contentBuffer.clear()
                                }
                                addContentItem(MessageRole.USER, listOf(part), deepSeekImageDetail)
                            }

                            is UIMessagePart.Text -> {
                                flushServerTools()
                                contentBuffer.add(part)
                            }

                            is UIMessagePart.ServerTool -> {
                                if (contentBuffer.isNotEmpty()) {
                                    addContentItem(MessageRole.ASSISTANT, contentBuffer, deepSeekImageDetail)
                                    contentBuffer.clear()
                                }
                                serverToolBuffer.add(part)
                            }

                            else -> flushServerTools()
                        }
                    }
                    flushServerTools()
                }

                is PartGroup.Tools -> {
                    flushServerTools()
                    // 先输出累积的内容
                    if (contentBuffer.isNotEmpty()) {
                        addContentItem(MessageRole.ASSISTANT, contentBuffer, deepSeekImageDetail)
                        contentBuffer.clear()
                    }

                    // 同一批并发工具调用需先输出全部 function_call，再输出对应结果。
                    group.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function_call")
                            put("call_id", tool.toolCallId)
                            put("name", tool.toolName)
                            tool.metadata?.get(RESPONSE_TOOL_NAMESPACE_METADATA_KEY)
                                ?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
                                ?.let { put("namespace", it) }
                            // 使用 inputAsJson() 归一化，避免流式中断导致的残缺 JSON 被发送
                            put("arguments", tool.inputAsJson().toString())
                        })
                    }
                    group.tools.forEach { tool ->
                        add(buildJsonObject {
                            put("type", "function_call_output")
                            put("call_id", tool.toolCallId)
                            val hasImage = tool.output.any { it is UIMessagePart.Image }
                            if (hasImage) {
                                putJsonArray("output") {
                                    tool.output.forEach { part ->
                                        when (part) {
                                            is UIMessagePart.Image -> add(buildJsonObject {
                                                part.encodeBase64().onSuccess { encoded ->
                                                    put("type", "input_image")
                                                    put("image_url", encoded.base64)
                                                    deepSeekImageDetail?.let { put("detail", it) }
                                                }.onFailure {
                                                    // Failure propagates to the structured application diagnostics.
                                                    put("type", "input_text")
                                                    put("text", "Error: Failed to encode image to base64")
                                                }
                                            })
                                            is UIMessagePart.Text -> add(buildJsonObject {
                                                put("type", "input_text")
                                                put("text", part.text)
                                            })
                                            else -> {}
                                        }
                                    }
                                }
                            } else {
                                put(
                                    "output",
                                    tool.output.filterIsInstance<UIMessagePart.Text>()
                                        .joinToString("\n") { it.text }
                                )
                            }
                        })
                    }
                }
            }
        }

        // 输出剩余内容
        if (contentBuffer.isNotEmpty()) {
            addContentItem(MessageRole.ASSISTANT, contentBuffer, deepSeekImageDetail)
        }
    }

    private fun UIMessagePart.ServerTool.openAIHistoryBlocks(): List<Pair<JsonObject, Int?>> {
        val metadata = metadataAs<ServerToolMetadata>()
        val protocol = metadata?.protocol
        if (protocol != null && protocol != ServerToolProtocol.OPENAI_RESPONSES) return emptyList()

        val rawCall = metadata?.call.takeIf { protocol == ServerToolProtocol.OPENAI_RESPONSES }
        val rawResult = metadata?.result.takeIf { protocol == ServerToolProtocol.OPENAI_RESPONSES }
        if (rawCall != null || rawResult != null) {
            return buildList {
                rawCall?.let { add(it to metadata?.callIndex) }
                rawResult?.let { add(it to metadata?.resultIndex) }
            }
        }

        return listOf(buildJsonObject {
            put("type", "${toolName.removeSuffix("_call")}_call")
            put("id", toolCallId)
            put("status", status.toOpenAIStatus())
            input?.let { input ->
                if (toolName.removeSuffix("_call") == "web_search") put("action", input)
                else if (input is JsonObject) input.forEach { (key, value) -> put(key, value) }
                else put("input", input)
            }
            output?.let { put("output", it) }
        } to metadata?.callIndex)
    }

    private fun JsonArrayBuilder.addUserItems(
        message: UIMessage,
        deepSeekImageDetail: String?,
        mediaParts: Map<UIMessagePart, JsonObject>,
    ) {
        val contentParts = message.parts.filter {
            it is UIMessagePart.Text || it is UIMessagePart.Image ||
                it is UIMessagePart.Audio || it is UIMessagePart.Video
        }
        if (contentParts.isNotEmpty()) {
            addContentItem(message.role, contentParts, deepSeekImageDetail, mediaParts)
        }
    }

    private fun JsonArrayBuilder.addContentItem(
        role: MessageRole,
        parts: List<UIMessagePart>,
        deepSeekImageDetail: String?,
        mediaParts: Map<UIMessagePart, JsonObject> = emptyMap(),
    ) {
        if (parts.isEmpty()) return

        add(buildJsonObject {
            put("role", JsonPrimitive(role.name.lowercase()))

            if (parts.isOnlyTextPart()) {
                put("content", (parts.first() as UIMessagePart.Text).text)
            } else {
                putJsonArray("content") {
                    parts.forEach { part ->
                        when (part) {
                            is UIMessagePart.Text -> {
                                add(buildJsonObject {
                                    put("type", if (role == MessageRole.USER) "input_text" else "output_text")
                                    put("text", part.text)
                                })
                            }

                            is UIMessagePart.Image -> {
                                add(buildJsonObject {
                                    part.encodeBase64().onSuccess { encodedImage ->
                                        put("type", "input_image")
                                        put("image_url", encodedImage.base64)
                                        deepSeekImageDetail?.let { put("detail", it) }
                                    }.onFailure {
                                        // Failure propagates to the structured application diagnostics.
                                        put("type", "input_text")
                                        put("text", "Error: Failed to encode image to base64")
                                    }
                                })
                            }

                            is UIMessagePart.Audio, is UIMessagePart.Video -> {
                                add(requireNotNull(mediaParts[part]) {
                                    "音视频附件未通过当前 Responses 端点校验，请检查所选模型与供应商支持的附件格式。"
                                })
                            }

                            else -> {}
                        }
                    }
                }
            }
        })
    }

    internal fun parseResponseOutput(jsonObject: JsonObject): TextGenerationResult {
        // Raw network content is not written to stdout.
        val outputs = jsonObject["output"]?.jsonArray ?: error("output not found")
        val parts = arrayListOf<UIMessagePart>()

        outputs.forEachIndexed { outputIndex, outputItem ->
            val output = outputItem.jsonObject
            val type = output["type"]?.jsonPrimitive?.content ?: error("output type not found")
            when (type) {
                "reasoning" -> {
                    val reasoningMetadata = OpenAIReasoningMetadata(
                        reasoningId = output["id"]?.jsonPrimitive?.contentOrNull,
                        encryptedContent = output["encrypted_content"]?.jsonPrimitive?.contentOrNull,
                    ).toMetadata()
                    val reasoningPartStart = parts.size
                    output["summary"].responseContentParts().forEach { part ->
                        val partType = part["type"]?.jsonPrimitive?.content ?: error("part type not found")
                        when (partType) {
                            "summary_text" -> {
                                val text = part["text"]?.jsonPrimitive?.content ?: error("text not found")
                                parts.add(
                                    UIMessagePart.Reasoning(
                                        reasoning = text,
                                        createdAt = Clock.System.now(),
                                        finishedAt = Clock.System.now(),
                                        metadata = reasoningMetadata,
                                        reasoningType = ReasoningType.SUMMARY_TEXT,
                                    )
                                )
                            }
                        }
                    }
                    output["content"].responseContentParts().forEach { part ->
                        if (part["type"]?.jsonPrimitive?.contentOrNull == "reasoning_text") {
                            parts.add(
                                UIMessagePart.Reasoning(
                                    reasoning = part["text"]?.jsonPrimitive?.content ?: error("text not found"),
                                    createdAt = Clock.System.now(),
                                    finishedAt = Clock.System.now(),
                                    metadata = reasoningMetadata,
                                    reasoningType = ReasoningType.REASONING_TEXT,
                                )
                            )
                        }
                    }
                    if (parts.size == reasoningPartStart) {
                        parts.add(
                            UIMessagePart.Reasoning(
                                reasoning = "",
                                createdAt = Clock.System.now(),
                                finishedAt = Clock.System.now(),
                                metadata = reasoningMetadata,
                                reasoningType = ReasoningType.REASONING_TEXT,
                            )
                        )
                    }
                }

                "function_call" -> {
                    val callId = output["call_id"]?.jsonPrimitive?.content ?: error("call_id not found")
                    val name = output["name"]?.jsonPrimitive?.content ?: error("name not found")
                    val arguments =
                        output["arguments"]?.toToolArgumentString() ?: error("arguments not found")
                    parts.add(
                        UIMessagePart.Tool(
                            toolCallId = callId,
                            toolName = name,
                            input = arguments,
                            output = emptyList(),
                            metadata = output.responseToolNamespaceMetadata(),
                        )
                    )
                }

                "tool_search_output" -> {
                    val result = output.toOpenAIServerToolResult(outputIndex)
                    val existingIndex = parts.indexOfLast { part ->
                        part is UIMessagePart.ServerTool &&
                            part.toolCallId == result.toolCallId &&
                            part.toolName == "tool_search" &&
                            part.metadataAs<ServerToolMetadata>()?.result == null
                    }
                    if (existingIndex >= 0) {
                        val existing = parts[existingIndex] as UIMessagePart.ServerTool
                        val existingMetadata = existing.metadataAs<ServerToolMetadata>()
                        parts[existingIndex] = existing.copy(
                            output = result.output,
                            status = ServerToolStatus.COMPLETED,
                            metadata = ServerToolMetadata(
                                protocol = ServerToolProtocol.OPENAI_RESPONSES,
                                call = existingMetadata?.call,
                                callIndex = existingMetadata?.callIndex,
                                result = output,
                                resultIndex = outputIndex,
                            ).toMetadata(),
                        )
                    } else {
                        parts.add(result)
                    }
                }

                "message" -> {
                    val content = output["content"].responseContentParts()
                    content.forEach { part ->
                        val partType = part["type"]?.jsonPrimitive?.content ?: error("part type not found")
                        when (partType) {
                            "output_text" -> {
                                val text = part["text"]?.jsonPrimitive?.content ?: error("text not found")
                                parts.add(
                                    UIMessagePart.Text(
                                        text = text
                                    )
                                )
                            }

                            "refusal" -> parts.add(UIMessagePart.Text(part["refusal"]?.jsonPrimitive?.content.orEmpty()))
                            else -> error("unknown part type $partType")
                        }
                    }
                }

                else -> if (isOpenAIServerToolCall(type)) {
                    parts.add(output.toOpenAIServerTool(callIndex = outputIndex))
                }
            }
        }

        return TextGenerationResult(
            id = jsonObject["id"]?.jsonPrimitive?.contentOrNull ?: "",
            model = jsonObject["model"]?.jsonPrimitive?.contentOrNull ?: "",
            message = UIMessage(
                role = MessageRole.ASSISTANT,
                parts = parts,
            ),
            finishReason = jsonObject["status"]?.jsonPrimitive?.contentOrNull,
            usage = parseTokenUsage(jsonObject["usage"]?.jsonObject)
        )
    }

    private fun parseTokenUsage(jsonObject: JsonObject?): TokenUsage? {
        if (jsonObject == null) return null
        return TokenUsage(
            promptTokens = jsonObject["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            completionTokens = jsonObject["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
            totalTokens = jsonObject["total_tokens"]?.jsonPrimitive?.intOrNull
                ?: ((jsonObject["input_tokens"]?.jsonPrimitive?.intOrNull ?: 0) + (jsonObject["output_tokens"]?.jsonPrimitive?.intOrNull ?: 0)),
            cachedTokens = jsonObject["input_tokens_details"]?.jsonObjectOrNull?.get("cached_tokens")?.jsonPrimitive?.intOrNull
                ?: 0
        )
    }
}

internal fun JsonObject.responseToolNamespaceMetadata(): JsonObject? {
    val namespace = this["namespace"]?.jsonPrimitive?.contentOrNull
        ?.takeIf(String::isNotBlank) ?: return null
    return buildJsonObject { put(RESPONSE_TOOL_NAMESPACE_METADATA_KEY, namespace) }
}

internal fun isOpenAIServerToolCall(type: String): Boolean =
    type.endsWith("_call") && type !in setOf(
        "function_call",
        "custom_tool_call",
        "computer_call",
        "local_shell_call",
        "shell_call",
        "image_generation_call",
    )

internal fun isOpenAIServerToolOutput(type: String): Boolean = type == "tool_search_output"

internal fun JsonObject.toOpenAIServerTool(callIndex: Int? = null): UIMessagePart.ServerTool {
    val type = get("type")?.jsonPrimitive?.contentOrNull ?: "server_tool_call"
    val protocolFields = setOf("type", "id", "call_id", "status", "result", "output")
    val input = get("action") ?: JsonObject(filterKeys { it !in protocolFields })
        .takeUnless { it.isEmpty() }
    return UIMessagePart.ServerTool(
        toolCallId = get("call_id")?.jsonPrimitive?.contentOrNull
            ?: get("id")?.jsonPrimitive?.contentOrNull ?: "",
        toolName = type.removeSuffix("_call"),
        input = input,
        output = get("output") ?: get("result"),
        status = get("status")?.jsonPrimitive?.contentOrNull.toServerToolStatus(),
        metadata = ServerToolMetadata(
            protocol = ServerToolProtocol.OPENAI_RESPONSES,
            call = this,
            callIndex = callIndex,
        ).toMetadata(),
    )
}

internal fun JsonObject.toOpenAIServerToolResult(resultIndex: Int? = null): UIMessagePart.ServerTool {
    val callId = get("call_id")?.jsonPrimitive?.contentOrNull
        ?: get("id")?.jsonPrimitive?.contentOrNull ?: ""
    return UIMessagePart.ServerTool(
        toolCallId = callId,
        toolName = "tool_search",
        output = this,
        status = ServerToolStatus.COMPLETED,
        metadata = ServerToolMetadata(
            protocol = ServerToolProtocol.OPENAI_RESPONSES,
            result = this,
            resultIndex = resultIndex,
        ).toMetadata(),
    )
}

internal fun String?.toServerToolStatus(): ServerToolStatus = when (this) {
    "completed" -> ServerToolStatus.COMPLETED
    "failed", "incomplete", "cancelled" -> ServerToolStatus.FAILED
    else -> ServerToolStatus.IN_PROGRESS
}

private fun ServerToolStatus.toOpenAIStatus(): String = when (this) {
    ServerToolStatus.IN_PROGRESS -> "in_progress"
    ServerToolStatus.COMPLETED -> "completed"
    ServerToolStatus.FAILED -> "failed"
}

private fun isModelAllowTemperature(params: TextGenerationParams): Boolean {
    return !ModelRegistry.OPENAI_O_MODELS.match(params.model.parameterModelId()) &&
        !isSubQSavant14Model(params.model.parameterModelId()) &&
        allowsOpenAISampling(params) &&
        !params.usesDeepSeekThinkingMode()
}

private fun List<UIMessagePart>.isOnlyTextPart(): Boolean {
    return size == 1 && first() is UIMessagePart.Text
}

internal data class ResponseProviderCapabilities(
    val supportsReasoningSummary: Boolean = true,
    val supportEncryptedContent: Boolean = true,
)

internal fun resolveResponseProviderCapabilities(host: String): ResponseProviderCapabilities {
    if (officialChatVendor("https://$host") in setOf(OfficialChatVendor.MIMO, OfficialChatVendor.KIMI, OfficialChatVendor.GLM)) {
        return ResponseProviderCapabilities(supportsReasoningSummary = false, supportEncryptedContent = false)
    }
    return when (host) {
        DEEPSEEK_API_HOST -> ResponseProviderCapabilities(
            supportsReasoningSummary = false,
            supportEncryptedContent = false,
        )

        "ark.cn-beijing.volces.com" -> ResponseProviderCapabilities(
            supportsReasoningSummary = false,
            supportEncryptedContent = false,
        )

        else -> ResponseProviderCapabilities()
    }
}

/** GLM documents singleton message content; OpenAI and Kimi return an array. */
private fun kotlinx.serialization.json.JsonElement?.responseContentParts(): List<JsonObject> = when (this) {
    null, kotlinx.serialization.json.JsonNull -> emptyList()
    is JsonObject -> listOf(this)
    is kotlinx.serialization.json.JsonArray -> map { it.jsonObject }
    else -> error("Responses content must be an object or array")
}
