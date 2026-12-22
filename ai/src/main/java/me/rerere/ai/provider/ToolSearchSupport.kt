package me.rerere.ai.provider

import me.rerere.ai.core.Tool
import me.rerere.ai.provider.providers.claude.resolveClaudeModelParameterSupport
import me.rerere.ai.provider.providers.openai.isOfficialOpenAIHost
import me.rerere.ai.provider.providers.openai.resolveOpenAIModelParameterSupport
import me.rerere.ai.provider.providers.openai.requestChannel
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Native tool search is enabled only for a model, provider and wire protocol
 * that the first-party APIs document. Compatible gateways keep ordinary tools.
 */
fun supportsNativeToolSearch(provider: ProviderSetting, model: Model): Boolean = when (provider) {
    is ProviderSetting.OpenAI -> {
        val support = resolveOpenAIModelParameterSupport(model.parameterModelId())
        isOfficialOpenAIHost(provider.baseUrl.toHttpUrlOrNull()?.host) &&
            provider.requestChannel() == ProviderRequestChannel.OPENAI_API &&
            support.supportsToolSearch &&
            (provider.useResponseApi || support.requiresResponsesForToolCalling)
    }

    is ProviderSetting.Claude -> {
        provider.baseUrl.toHttpUrlOrNull()?.host == ANTHROPIC_API_HOST &&
            resolveClaudeModelParameterSupport(model.parameterModelId()).supportsToolSearch
    }

    is ProviderSetting.Google -> false
}

/** Keep a small discovery surface and TTS eagerly available; defer larger app tools. */
fun List<Tool>.forNativeToolSearch(enabled: Boolean): List<Tool> = map { tool ->
    tool.copy(deferLoading = enabled && tool.name !in NATIVE_TOOL_SEARCH_EAGER_TOOLS)
}

private const val ANTHROPIC_API_HOST = "api.anthropic.com"

private val NATIVE_TOOL_SEARCH_EAGER_TOOLS = setOf(
    "get_session_capabilities",
    "get_text_capabilities",
    "get_other_capabilities",
    "text_to_speech",
)
