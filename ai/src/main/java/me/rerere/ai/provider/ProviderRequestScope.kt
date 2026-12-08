package me.rerere.ai.provider

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.provider.providers.openai.shouldUseResponsesApi
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

/** Local identity only: changing accounts/endpoints must invalidate provider-owned state. */
fun ProviderSetting.connectionCacheIdentity(): String {
    val endpoint = gatewayBaseUrl().trim().let { it.toHttpUrlOrNull()?.toString() ?: it }.trimEnd('/')
    val fields = listOf(id.toString(), endpoint, gatewayApiKey()) + when (this) {
        is ProviderSetting.OpenAI -> listOf("openai", chatCompletionsPath, useResponseApi.toString())
        is ProviderSetting.Google -> listOf("google", vertexAI.toString(), useInteractionsApi.toString(),
            useServiceAccount.toString(), serviceAccountEmail.trim(), privateKey.trim(), projectId, location)
        is ProviderSetting.Claude -> listOf("claude")
    }
    // Hash the entire tuple; no credential, URL or private key is persisted in the identity.
    return gatewayHash(JsonArray(fields.map(::JsonPrimitive)).toString())
}

fun ProviderSetting.requestSessionScope(model: Model): String {
    val protocol = when (this) {
        is ProviderSetting.OpenAI -> if (!model.isDecisionModel() && shouldUseResponsesApi(TextGenerationParams(model)))
            "openai-responses" else "openai-chat"
        is ProviderSetting.Google -> if (useInteractionsApi) "google-interactions" else "google-generate-content"
        is ProviderSetting.Claude -> "anthropic-messages"
    }
    return gatewayHash(JsonArray(listOf(connectionCacheIdentity(), protocol, model.modelId).map(::JsonPrimitive)).toString())
}

internal fun ProviderSetting.uploadedMediaCacheKey(file: File): String = gatewayHash(
    JsonArray(listOf(connectionCacheIdentity(), file.absolutePath, file.length().toString(), file.lastModified().toString())
        .map(::JsonPrimitive)).toString()
)
