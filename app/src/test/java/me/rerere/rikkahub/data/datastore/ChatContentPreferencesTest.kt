package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.*
import org.junit.Test

class ChatContentPreferencesTest {
    @Test fun `absent global flag preserves legacy enabled provider and then persists globally`() {
        val settings=Settings(providers=listOf(ProviderSetting.OpenAI(preprocessGeminiAudio=true)))
        val migrated=settings.withGeneralAudioPreprocessing()
        assertTrue(migrated.displaySetting.preprocessGeminiAudio == true)
        val restored=JsonInstant.decodeFromString<Settings>(JsonInstant.encodeToString(migrated))
        assertTrue(restored.geminiAudioPreprocessingEnabled())
        assertEquals(migrated,migrated.withGeneralAudioPreprocessing())
    }

    @Test fun `global false cannot be reenabled by a legacy provider or switching provider`() {
        val provider=ProviderSetting.OpenAI(preprocessGeminiAudio=true)
        val settings=Settings(displaySetting=DisplaySetting(preprocessGeminiAudio=false),providers=listOf(provider))
        assertFalse(settings.withGeneralAudioPreprocessing().geminiAudioPreprocessingEnabled())
        assertFalse(settings.copy(providers=listOf(ProviderSetting.Google(),provider)).geminiAudioPreprocessingEnabled())
    }

    @Test fun `legacy model override is preserved when moving to the global option`() {
        val provider=ProviderSetting.OpenAI(models=listOf(Model(modelId="gemini-test",
            providerOverwrite=ProviderSetting.OpenAI(preprocessGeminiAudio=true))))
        assertTrue(Settings(providers=listOf(provider)).withGeneralAudioPreprocessing().geminiAudioPreprocessingEnabled())
    }

    @Test fun `fresh and disabled legacy settings keep audio unchanged by default`() {
        assertFalse(Settings(providers=emptyList()).withGeneralAudioPreprocessing().geminiAudioPreprocessingEnabled())
        assertFalse(Settings(providers=listOf(ProviderSetting.OpenAI())).geminiAudioPreprocessingEnabled())
    }

    @Test fun `old quote master switch is preserved and gradient remains the prior default`() {
        val disabled=decodeDisplaySetting("""{"highlightQuotedText":false,"fontSizeRatio":1.2}""")
        assertFalse(disabled.usesQuoteGradient())
        assertEquals(1.2f,disabled.fontSizeRatio)
        assertTrue(decodeDisplaySetting("{}").usesQuoteGradient())
    }

    @Test fun `missing regional font fields keep the system font on upgrade`() {
        val restored = decodeDisplaySetting("{}")
        assertEquals("", restored.regionalFontZhHans)
        assertEquals("", restored.regionalFontZhHant)
        assertEquals("", restored.regionalFontJapanese)
    }

    @Test fun `solid and disabled quotes never request background gradient fields`() {
        assertFalse(DisplaySetting(quoteHighlightStyle=QuoteHighlightStyle.SOLID).usesQuoteGradient())
        assertFalse(DisplaySetting(highlightQuotedText=false).usesQuoteGradient())
        for (style in QuoteHighlightStyle.entries) {
            val input=DisplaySetting(quoteHighlightStyle=style,preprocessGeminiAudio=false)
            assertEquals(input,decodeDisplaySetting(JsonInstant.encodeToString(input)))
        }
    }
}
