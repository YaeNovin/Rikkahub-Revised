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
import me.rerere.tts.provider.buildXaiSpeechRequest
import me.rerere.tts.provider.binarySpeechFormat
import me.rerere.tts.provider.speechEndpoint
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private const val TAG = "XAITTSProvider"

class XAITTSProvider : TTSProvider<TTSProviderSetting.XAI> {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.XAI,
        request: TTSRequest
    ): Flow<AudioChunk> = flow {
        val requestBody = buildXaiSpeechRequest(providerSetting, request)

        Log.i(TAG, "Speech request: voice=${providerSetting.voiceId}")

        val httpRequest = Request.Builder()
            .url(speechEndpoint(providerSetting.baseUrl, "/tts"))
            .addHeader("Authorization", "Bearer ${providerSetting.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(httpRequest).awaitAndUse { response ->

            if (!response.isSuccessful) {
                val errorBody = response.body?.string()
                Log.e(TAG, "generateSpeech: ${response.code} ${response.message}")
                Log.e(TAG, "generateSpeech: $errorBody")
                throw Exception("xAI TTS request failed: ${response.code} ${response.message}")
            }

            val audioData = response.body.bytes()

            emit(
                AudioChunk(
                    data = audioData,
                    format = binarySpeechFormat(providerSetting.format),
                    sampleRate = providerSetting.sampleRate,
                    isLast = true,
                    metadata = mapOf(
                        "provider" to "xai",
                        "voice_id" to providerSetting.voiceId,
                        "language" to providerSetting.language
                    )
                )
            )
        }
    }
}
