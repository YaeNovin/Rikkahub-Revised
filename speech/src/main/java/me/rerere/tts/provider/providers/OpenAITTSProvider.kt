package me.rerere.tts.provider.providers

import android.content.Context
import me.rerere.common.http.awaitAndUse
import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.AudioFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.provider.TTSProvider
import me.rerere.tts.provider.TTSProviderSetting
import me.rerere.tts.provider.buildOpenAiSpeechRequest
import me.rerere.tts.provider.binarySpeechFormat
import me.rerere.tts.provider.speechEndpoint
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private const val TAG = "OpenAITTSProvider"

class OpenAITTSProvider : TTSProvider<TTSProviderSetting.OpenAI> {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.OpenAI,
        request: TTSRequest
    ): Flow<AudioChunk> = flow {
        val requestBody = buildOpenAiSpeechRequest(providerSetting, request)

        Log.i(TAG, "Speech request: model=${providerSetting.model}")

        val httpRequest = Request.Builder()
            .url(speechEndpoint(providerSetting.baseUrl, "/audio/speech"))
            .addHeader("Authorization", "Bearer ${providerSetting.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(httpRequest).awaitAndUse { response ->

            if (!response.isSuccessful) {
                throw Exception("TTS request failed: ${response.code} ${response.message}")
            }

            val audioData = response.body.bytes()

            emit(
                AudioChunk(
                    data = audioData,
                    format = binarySpeechFormat(providerSetting.responseFormat),
                    sampleRate = if (providerSetting.responseFormat == "pcm") 24000 else null,
                    isLast = true,
                    metadata = mapOf(
                        "provider" to "openai",
                        "model" to providerSetting.model,
                        "voice" to providerSetting.voice
                    )
                )
            )
        }
    }
}
