package me.rerere.tts.provider.providers

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import me.rerere.common.http.SseEvent
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.QwenSpeechDecoder
import me.rerere.tts.provider.TTSProvider
import me.rerere.tts.provider.TTSProviderSetting
import me.rerere.tts.provider.buildQwenSpeechRequest
import me.rerere.tts.provider.qwenSpeechUrl
import me.rerere.tts.provider.speechSseFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class QwenTTSProvider : TTSProvider<TTSProviderSetting.Qwen> {
    private val httpClient = OkHttpClient.Builder().readTimeout(120, TimeUnit.SECONDS).build()

    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Qwen,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val httpRequest = Request.Builder()
            .url(qwenSpeechUrl(providerSetting))
            .header("Authorization", "Bearer ${providerSetting.apiKey}")
            .header("X-DashScope-SSE", "enable")
            .post(buildQwenSpeechRequest(providerSetting, request).toString().toRequestBody("application/json".toMediaType()))
            .build()
        val decoder = QwenSpeechDecoder(providerSetting.model, providerSetting.voice)
        httpClient.speechSseFlow(httpRequest).collect { event ->
            if (event is SseEvent.Event) decoder.decode(event.data, event.type)?.let { emit(it) }
        }
        decoder.finish()
    }
}
