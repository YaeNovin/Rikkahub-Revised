package me.rerere.ai.provider.providers.google

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.provider.ProviderRequestException
import me.rerere.ai.provider.stream.DecodeResult
import me.rerere.ai.provider.stream.SseEvent
import me.rerere.ai.provider.stream.StreamChunkDecoder
import me.rerere.ai.provider.stream.prematureStreamTermination
import me.rerere.ai.ui.GoogleThoughtMetadata
import me.rerere.ai.ui.ServerToolStatus
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.toMetadata
import me.rerere.ai.util.json
import me.rerere.common.http.jsonPrimitiveOrNull
import kotlin.time.Clock

internal class GoogleStreamDecoder(
    private val responseId: String,
    private val model: String,
    private val expectsImageOutput: Boolean = false,
) : StreamChunkDecoder {
    private val streamState = GoogleStreamState()
    private var finishReason: String? = null
    private var finished = false
    private var toolSequence = 0
    private val providerToolIds = mutableMapOf<String, String>()
    private val providerToolNames = mutableMapOf<String, String>()
    private val localToolNames = mutableMapOf<String, String>()
    private val awaitingToolArguments = linkedSetOf<String>()
    // Some Gemini-compatible relays split a function call across parts and omit `name` from
    // continuation parts. Keep the most recent nameless-provider call available for merging.
    private var lastToolCallId: String? = null
    private var lastToolName: String? = null

    override fun accept(event: SseEvent): DecodeResult {
        if (finished) return DecodeResult(completed = true)
        if (event.data == "[DONE]") return DecodeResult(finish(), completed = true)

        val jsonData = json.parseToJsonElement(event.data).jsonObject
        val blockedReason = jsonData["promptFeedback"]?.jsonObject
            ?.get("blockReason")?.jsonPrimitiveOrNull?.contentOrNull
        if (blockedReason != null) error("Prompt feedback: $blockedReason")

        val chunks = buildList {
            parseUsage(jsonData["usageMetadata"] as? JsonObject)?.let { add(StreamChunk.Usage(it)) }
            val candidate = jsonData["candidates"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@buildList
            candidate["finishReason"]?.jsonPrimitive?.contentOrNull?.let { finishReason = it }
            val content = candidate["content"] as? JsonObject ?: JsonObject(emptyMap())
            val message = parseMessage(content, candidate)
            addAll(streamState.append(message, responseId))
        }
        return DecodeResult(chunks)
    }

    override fun onClosed(): List<StreamChunk> {
        if (finished) return emptyList()
        // A few relays close the SSE stream immediately after a complete client-tool call and
        // omit the final candidate.finishReason. Keep that actionable call instead of turning it
        // into the generic interrupted-generation error. Empty image responses remain guarded.
        if (finishReason == null && (!expectsImageOutput || !streamState.hasFinalOutput)) {
            prematureStreamTermination("Google generateContent")
        }
        return finish()
    }

    private fun finish(): List<StreamChunk> {
        if (finished) return emptyList()
        finished = true
        if (expectsImageOutput && !streamState.hasFinalOutput) {
            throw ProviderRequestException(
                statusCode = 503,
                retryAfterMillis = null,
                message = "Google image generation ended without a final image or text response",
            )
        }
        return streamState.finish(finishReason, responseId, model)
    }

    private fun parseMessage(content: JsonObject, candidate: JsonObject): UIMessage = UIMessage(
        role = MessageRole.ASSISTANT,
        parts = content["parts"]?.jsonArray?.mapNotNull { parsePart(it.jsonObject) }.orEmpty(),
        annotations = parseGoogleGroundingAnnotations(candidate),
    )

    private fun parsePart(part: JsonObject): UIMessagePart? = when {
        part.containsKey("toolCall") || part.containsKey("toolResponse") -> parseGoogleServerToolPart(part)
        part.containsKey("text") -> {
            val text = part["text"]?.jsonPrimitive?.contentOrNull ?: ""
            val metadata = part["thoughtSignature"]?.jsonPrimitive?.contentOrNull
                ?.let { GoogleThoughtMetadata(thoughtSignature = it).toMetadata() }
            if (part["thought"]?.jsonPrimitive?.booleanOrNull == true) {
                UIMessagePart.Reasoning(text, Clock.System.now(), null, metadata)
            } else {
                UIMessagePart.Text(text, metadata)
            }
        }
        part.containsKey("functionCall") -> {
            val functionCall = part["functionCall"] as? JsonObject
                ?: error("Gemini functionCall must be a JSON object")
            val explicitToolName = functionCall["name"]?.let { value ->
                runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()
            }
                ?.takeIf { it.isNotBlank() }
            val functionCallId = functionCall["id"]?.let { value ->
                runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()
            }
                ?.takeIf { it.isNotBlank() }
            val pending = awaitingToolArguments.filter { explicitToolName == null || localToolNames[it] == explicitToolName }
            require(functionCallId != null || pending.size <= 1) {
                "Gemini 并行工具调用的后续分片缺少 ID，无法确定参数归属，已停止该响应。"
            }
            val toolCallId = when {
                functionCallId != null -> providerToolIds.getOrPut(functionCallId) {
                    "$responseId:tool-${++toolSequence}"
                }
                // Gemini/OpenAI-compatible relays may omit the provider call id on
                // continuation parts. Reuse the open call while the name stays the same,
                // otherwise its args would become a second, incomplete tool message.
                pending.size == 1 -> pending.single()
                explicitToolName == null -> lastToolCallId
                else -> "$responseId:tool-${++toolSequence}"
            }
            val toolName = explicitToolName ?: if (functionCallId != null) {
                providerToolNames[functionCallId]
            } else {
                localToolNames[toolCallId] ?: lastToolName
            }
            // A nameless part without an earlier call is not actionable. Compatible relays have
            // been observed to emit an empty functionCall marker before the actual named part;
            // dropping that marker prevents a spurious empty ask_user invocation.
            if (toolCallId == null || toolName.isNullOrBlank()) return null
            if (functionCallId != null) {
                require(providerToolNames[functionCallId].let { it == null || it == toolName }) {
                    "Gemini 在同一次响应中将同一调用 ID 用于不同工具，已停止该响应。"
                }
                providerToolNames[functionCallId] = toolName
            }
            val argsElement = functionCall["args"] ?: functionCall["arguments"] ?: functionCall["input"] ?: functionCall["parameters"]
            val isEmptyArgs = argsElement == null || argsElement is JsonNull || (argsElement is JsonObject && argsElement.isEmpty())
            if (isEmptyArgs) awaitingToolArguments += toolCallId else awaitingToolArguments -= toolCallId
            localToolNames[toolCallId] = toolName
            lastToolCallId = toolCallId
            lastToolName = toolName
            UIMessagePart.Tool(
                // Gemini 3 supplies a stable ID that must be echoed in functionResponse.
                // For older models, keep a local ID but leave functionCallId null.
                toolCallId = toolCallId,
                toolName = toolName,
                // A null args marker is an empty incremental fragment, not literal input. Treating
                // it as the string "null" would corrupt the following JSON args fragment.
                input = argsElement?.let {
                    when {
                        it is JsonNull -> ""
                        it is JsonObject && it.isEmpty() -> ""
                        else -> it.toString()
                    }
                }
                    .orEmpty(),
                output = emptyList(),
                metadata = GoogleThoughtMetadata(
                    thoughtSignature = part["thoughtSignature"]?.jsonPrimitive?.contentOrNull,
                    functionCallId = functionCallId ?: providerToolIds.entries.firstOrNull { it.value == toolCallId }?.key,
                ).toMetadata(),
            )
        }
        part.containsKey("inlineData") -> {
            val inlineData = part["inlineData"]!!.jsonObject
            val mimeType = inlineData["mimeType"]?.jsonPrimitive?.contentOrNull ?: "image/png"
            require(mimeType.startsWith("image/")) { "Only image mime type is supported" }
            if (part["thought"]?.jsonPrimitive?.booleanOrNull == true) {
                UIMessagePart.Reasoning("[Draft Image]\n", Clock.System.now(), null)
            } else {
                UIMessagePart.Image(
                    url = "data:$mimeType;base64,${inlineData["data"]?.jsonPrimitive?.contentOrNull ?: ""}",
                    metadata = GoogleThoughtMetadata(
                        thoughtSignature = part["thoughtSignature"]?.jsonPrimitive?.contentOrNull,
                    ).toMetadata(),
                )
            }
        }
        else -> error("unknown message part type: $part")
    }

    private fun parseUsage(usage: JsonObject?): TokenUsage? {
        if (usage == null) return null
        val promptTokens = usage["promptTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val thoughtTokens = usage["thoughtsTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val cachedTokens = usage["cachedContentTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val candidateTokens = usage["candidatesTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        val totalTokens = usage["totalTokenCount"]?.jsonPrimitiveOrNull?.intOrNull ?: 0
        return TokenUsage(
            promptTokens = promptTokens,
            completionTokens = candidateTokens + thoughtTokens,
            totalTokens = totalTokens,
            cachedTokens = cachedTokens,
        )
    }

    private class GoogleStreamState {
        private var sequence = 0
        private var textId: String? = null
        private var reasoningId: String? = null
        private var imageId: String? = null
        private val openToolIds = linkedSetOf<String>()
        private val serverCalls = mutableMapOf<String, String>()
        private val openServerCallIds = linkedSetOf<String>()
        var hasFinalOutput: Boolean = false
            private set

        fun append(message: UIMessage, responseId: String): List<StreamChunk> = buildList {
            val imageCount = message.parts.count { it is UIMessagePart.Image }
            var emittedImages = 0
            message.parts.forEach { part ->
                when (part) {
                    is UIMessagePart.ServerTool -> {
                        addAll(closeText()); addAll(closeReasoning()); addAll(closeImage()); addAll(closeTools())
                        val invocationId = part.googleServerInvocationId()
                        val isResult = part.googleWirePart()?.containsKey("toolResponse") == true
                        if (isResult && invocationId != null) serverCalls.remove(invocationId)?.let { callId ->
                            // Update the UI call, but keep the raw result in its own ordered part.
                            add(StreamChunk.ServerToolEnd(callId, output = part.output, status = part.status))
                            openServerCallIds.remove(callId)
                        }
                        if (!isResult) {
                            openServerCallIds += part.toolCallId
                            if (invocationId != null) serverCalls[invocationId] = part.toolCallId
                        }
                        add(StreamChunk.ServerToolStart(part.toolCallId, part.toolName, part.input, part.metadata))
                        if (isResult) add(StreamChunk.ServerToolEnd(part.toolCallId, output = part.output, status = part.status, metadata = part.metadata))
                    }
                    is UIMessagePart.Text -> if (part.text.isNotEmpty() || part.metadata != null) {
                        if (part.text.isNotEmpty()) hasFinalOutput = true
                        addAll(closeReasoning()); addAll(closeImage()); addAll(closeTools())
                        val id = textId ?: nextId(responseId, "text").also {
                            textId = it; add(StreamChunk.TextStart(it))
                        }
                        add(StreamChunk.TextDelta(id, part.text, part.metadata))
                    }
                    is UIMessagePart.Reasoning -> if (part.reasoning.isNotEmpty() || part.metadata != null) {
                        addAll(closeText()); addAll(closeImage()); addAll(closeTools())
                        val id = reasoningId ?: nextId(responseId, "reasoning").also {
                            reasoningId = it; add(StreamChunk.ReasoningStart(it, part.metadata))
                        }
                        add(StreamChunk.ReasoningDelta(id, part.reasoning, part.metadata))
                    }
                    is UIMessagePart.Tool -> {
                        // A tool-only turn is a complete, actionable Gemini response. Image-capable
                        // models may call client tools before producing text or an image, so the
                        // image-output guard must not turn this into a premature stream failure.
                        hasFinalOutput = true
                        addAll(closeText()); addAll(closeReasoning()); addAll(closeImage())
                        val id = part.toolCallId.ifBlank { nextId(responseId, "tool") }
                        if (openToolIds.add(id)) add(StreamChunk.ToolCallStart(id, part.toolName, part.metadata))
                        if (part.input.isNotEmpty()) {
                            add(StreamChunk.ToolCallDelta(id, inputDelta = part.input, metadata = part.metadata))
                        }
                    }
                    is UIMessagePart.Image -> {
                        if (part.url.substringAfter(";base64,", part.url).isNotBlank()) {
                            hasFinalOutput = true
                        }
                        addAll(closeText()); addAll(closeReasoning()); addAll(closeTools())
                        if (imageCount > 1 && emittedImages > 0) addAll(closeImage())
                        val id = imageId ?: nextId(responseId, "image").also {
                            imageId = it
                            add(StreamChunk.ImageStart(
                                id = it,
                                mimeType = part.url.substringAfter("data:").substringBefore(";base64,"),
                                metadata = part.metadata,
                            ))
                        }
                        add(StreamChunk.ImageDelta(id, part.url.substringAfter(";base64,", part.url), part.metadata))
                        emittedImages++
                    }
                    else -> Unit
                }
            }
            if (message.annotations.isNotEmpty()) add(StreamChunk.Annotations(message.annotations))
        }

        fun finish(reason: String?, responseId: String, model: String): List<StreamChunk> = buildList {
            addAll(closeText()); addAll(closeReasoning()); addAll(closeImage()); addAll(closeTools())
            openServerCallIds.forEach { add(StreamChunk.ServerToolEnd(it, status = ServerToolStatus.FAILED)) }
            openServerCallIds.clear()
            serverCalls.clear()
            add(StreamChunk.Finish(reason, responseId, model))
        }

        private fun closeText() = textId?.let { textId = null; listOf(StreamChunk.TextEnd(it)) }.orEmpty()
        private fun closeReasoning() = reasoningId?.let {
            reasoningId = null; listOf(StreamChunk.ReasoningEnd(it))
        }.orEmpty()
        private fun closeImage() = imageId?.let { imageId = null; listOf(StreamChunk.ImageEnd(it)) }.orEmpty()
        private fun closeTools() = openToolIds.toList().map { StreamChunk.ToolCallEnd(it) }.also {
            openToolIds.clear()
        }
        private fun nextId(responseId: String, kind: String): String =
            "$responseId:$kind-${++sequence}"
    }
}
