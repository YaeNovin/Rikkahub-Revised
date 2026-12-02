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
import me.rerere.tts.provider.buildFishSpeechRequest
import me.rerere.tts.provider.speechEndpoint
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private const val TAG = "FishAudioTTSProvider"

class FishAudioTTSProvider : TTSProvider<TTSProviderSetting.FishAudio> {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.FishAudio,
        request: TTSRequest
    ): Flow<AudioChunk> = flow {
        val requestBody = buildFishSpeechRequest(providerSetting, request)

        Log.i(TAG, "generateSpeech: model=${providerSetting.model}, referenceId=${providerSetting.referenceId}")

        val httpRequest = Request.Builder()
            .url(speechEndpoint(providerSetting.baseUrl, "/v1/tts"))
            .addHeader("Authorization", "Bearer ${providerSetting.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("model", providerSetting.model)
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(httpRequest).awaitAndUse { response ->

            if (!response.isSuccessful) {
                val errorBody = response.body?.string()
                Log.e(TAG, "generateSpeech: ${response.code} ${response.message}")
                Log.e(TAG, "generateSpeech: $errorBody")
                throw Exception("Fish Audio TTS request failed: ${response.code} ${response.message}")
            }

            val audioData = response.body.bytes()

            val audioFormat = when (providerSetting.format.lowercase()) {
                "mp3" -> AudioFormat.MP3
                "wav" -> AudioFormat.WAV
                "pcm" -> AudioFormat.PCM
                "opus" -> AudioFormat.OPUS
                else -> AudioFormat.MP3
            }

            emit(
                AudioChunk(
                    data = audioData,
                    format = audioFormat,
                    isLast = true,
                    metadata = mapOf(
                        "provider" to "fish-audio",
                        "model" to providerSetting.model,
                        "referenceId" to providerSetting.referenceId
                    )
                )
            )
        }
    }
}
