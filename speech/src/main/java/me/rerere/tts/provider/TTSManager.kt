package me.rerere.tts.provider

import android.content.Context
import kotlinx.coroutines.flow.Flow
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.providers.ElevenLabsTTSProvider
import me.rerere.tts.provider.providers.FishAudioTTSProvider
import me.rerere.tts.provider.providers.GeminiTTSProvider
import me.rerere.tts.provider.providers.GroqTTSProvider
import me.rerere.tts.provider.providers.MiMoTTSProvider
import me.rerere.tts.provider.providers.MiniMaxTTSProvider
import me.rerere.tts.provider.providers.OpenAITTSProvider
import me.rerere.tts.provider.providers.QwenTTSProvider
import me.rerere.tts.provider.providers.StepTTSProvider
import me.rerere.tts.provider.providers.SystemTTSProvider
import me.rerere.tts.provider.providers.XAITTSProvider

class TTSManager(private val context: Context) {
    private val openAIProvider = OpenAITTSProvider()
    private val geminiProvider = GeminiTTSProvider()
    private val systemProvider = SystemTTSProvider()
    private val miniMaxProvider = MiniMaxTTSProvider()
    private val qwenProvider = QwenTTSProvider()
    private val groqProvider = GroqTTSProvider()
    private val xaiProvider = XAITTSProvider()
    private val miMoProvider = MiMoTTSProvider()
    private val stepProvider = StepTTSProvider()
    private val elevenLabsProvider = ElevenLabsTTSProvider()
    private val fishAudioProvider = FishAudioTTSProvider()

    fun generateSpeech(
        providerSetting: TTSProviderSetting,
        request: TTSRequest
    ): Flow<AudioChunk> {
        val resolved = providerSetting.resolveSpeechRequest(request).request
        return when (providerSetting) {
            is TTSProviderSetting.OpenAI -> openAIProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.Gemini -> geminiProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.SystemTTS -> systemProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.MiniMax -> miniMaxProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.Qwen -> qwenProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.Groq -> groqProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.XAI -> xaiProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.MiMo -> miMoProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.ElevenLabs -> elevenLabsProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.FishAudio -> fishAudioProvider.generateSpeech(context, providerSetting, resolved)
            is TTSProviderSetting.Step -> stepProvider.generateSpeech(context, providerSetting, resolved)
        }
    }

    /** JSON contract derived from the same model capabilities as the serializers. */
    fun getPromptGuidance(providerSetting: TTSProviderSetting): String = providerSetting.speechToolGuidance()
}
