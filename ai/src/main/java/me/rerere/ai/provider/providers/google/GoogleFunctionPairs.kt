package me.rerere.ai.provider.providers.google

import kotlinx.serialization.json.*
import me.rerere.ai.provider.ToolHistoryContextException

private data class GoogleCall(val id: String?, val name: String)

private fun invalidPairs(detail: String): Nothing =
    throw ToolHistoryContextException("Google 工具上下文不完整：$detail。请检查历史工具调用或自定义请求正文。")

private fun JsonObject.callString(key: String, required: Boolean): String? {
    val value = get(key) ?: return if (required) invalidPairs("缺少 $key") else null
    val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)
    return text ?: invalidPairs("$key 必须为非空字符串")
}

private fun JsonObject.functionCall() = GoogleCall(callString("id", false), callString("name", true)!!)

private fun List<GoogleCall>.requireUniqueIds() {
    val ids = mapNotNull { it.id }
    if (ids.distinct().size != ids.size) invalidPairs("同一批调用包含重复 ID")
}

/** Check the final wire body, after custom overrides. Never rewrite model IDs or signatures. */
internal fun JsonObject.withValidatedGoogleFunctionPairs(): JsonObject = apply {
    val contents = get("contents") as? JsonArray ?: return@apply
    var pending = emptyList<GoogleCall>()
    contents.forEach { item ->
        val content = item as? JsonObject ?: return@forEach
        val parts = (content["parts"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        fun functions(camel: String, snake: String) = parts.mapNotNull { part ->
            val value = part[camel] ?: part[snake] ?: return@mapNotNull null
            value as? JsonObject ?: invalidPairs("$camel 必须为对象")
        }
        val calls = functions("functionCall", "function_call")
        val responses = functions("functionResponse", "function_response")
        if (pending.isNotEmpty()) {
            if (content["role"] != JsonPrimitive("user") || responses.size != pending.size || calls.isNotEmpty())
                invalidPairs("调用后必须紧跟数量相同的结果")
            val remaining = pending.toMutableList()
            responses.forEach { response ->
                val id = response.callString("id", false)
                val name = response.callString("name", true)
                // Older Gemini calls omit IDs. Preserve their positional/name matching;
                // never promote the app's local bookkeeping IDs to provider-issued IDs.
                val index = remaining.indexOfFirst { it.id == id && it.name == name }
                if (index < 0) invalidPairs("结果的 ID 或名称没有对应调用，或结果重复")
                remaining.removeAt(index)
            }
            pending = emptyList()
        } else if (responses.isNotEmpty()) invalidPairs("存在没有前置调用的结果")
        if (calls.isNotEmpty()) {
            if (content["role"] != JsonPrimitive("model")) invalidPairs("调用必须位于 model 消息")
            pending = calls.map { it.functionCall() }.also { it.requireUniqueIds() }
        }
    }
    if (pending.isNotEmpty()) invalidPairs("存在缺少结果的调用")
}

internal fun JsonObject.withValidatedInteractionFunctionPairs(): JsonObject = apply {
    val input = get("input") as? JsonArray ?: return@apply
    val pending = mutableListOf<GoogleCall>()
    input.filterIsInstance<JsonObject>().forEach { step ->
        when (step["type"]) {
            JsonPrimitive("function_call") -> {
                val call = step.functionCall()
                if (call.id == null) invalidPairs("Interactions 调用缺少 ID")
                pending += call
                pending.requireUniqueIds()
            }
            JsonPrimitive("function_result") -> {
                val id = step.callString("call_id", true)
                val name = step.callString("name", true)
                val index = pending.indexOfFirst { it.id == id && it.name == name }
                if (index < 0) invalidPairs("Interactions 结果的 ID 或名称没有对应调用，或结果重复")
                pending.removeAt(index)
            }
            JsonPrimitive("user_input"), JsonPrimitive("model_output") ->
                if (pending.isNotEmpty()) invalidPairs("Interactions 调用结果被其他消息隔断")
            else -> Unit
        }
    }
    if (pending.isNotEmpty()) invalidPairs("Interactions 调用缺少结果")
}

/** A complete response must not dispatch the same provider ID as two local executions. */
internal fun validateGoogleResponseFunctionIds(parts: JsonArray) {
    try { parts.filterIsInstance<JsonObject>().mapNotNull { (it["functionCall"] as? JsonObject)
        ?.takeIf { call -> (call["name"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true }
        ?.functionCall() }.requireUniqueIds() } catch (error: ToolHistoryContextException) {
        throw ToolHistoryContextException(error.message.orEmpty(), requestHistory = false)
    }
}
