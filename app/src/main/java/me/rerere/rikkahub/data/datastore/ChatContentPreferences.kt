package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.Serializable
import me.rerere.ai.provider.ProviderSetting

@Serializable
enum class QuoteHighlightStyle { SOLID, GRADIENT }

internal fun DisplaySetting.usesQuoteGradient(): Boolean =
    highlightQuotedText && quoteHighlightStyle == QuoteHighlightStyle.GRADIENT

/** A missing global preference is a legacy configuration. Preserve an enabled
 * provider or model override once; an explicit global false always wins. */
internal fun Settings.geminiAudioPreprocessingEnabled(): Boolean =
    displaySetting.preprocessGeminiAudio ?: providers.any { provider ->
        (provider as? ProviderSetting.OpenAI)?.preprocessGeminiAudio == true ||
            provider.models.any { (it.providerOverwrite as? ProviderSetting.OpenAI)?.preprocessGeminiAudio == true }
    }

internal fun Settings.withGeneralAudioPreprocessing(): Settings =
    if (displaySetting.preprocessGeminiAudio != null) this
    else copy(displaySetting=displaySetting.copy(preprocessGeminiAudio=geminiAudioPreprocessingEnabled()))
