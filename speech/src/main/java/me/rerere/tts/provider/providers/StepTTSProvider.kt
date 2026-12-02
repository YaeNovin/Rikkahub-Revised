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
import me.rerere.tts.provider.buildStepSpeechRequest
import me.rerere.tts.provider.binarySpeechFormat
import me.rerere.tts.provider.speechEndpoint
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private const val TAG = "StepTTSProvider"

// StepFun /v1/audio/speech 返回的二进制格式按 responseFormat 决定
private val JSON_MEDIA_TYPE = "application/json".toMediaType()

/**
 * 阶跃星辰 Step TTS 适配器。
 *
 * 走 [POST {baseUrl}/v1/audio/speech] 非流式接口, 一次性 POST 文本, 服务端返回完整音频
 * 二进制 (mp3/wav/pcm/opus/flac)。鉴权用标准 `Authorization: Bearer sk-xxx`。
 *
 * REST 请求使用官方 snake_case 字段；SDK 的 camelCase 属性名不能直接作为 HTTP 字段。
 *
 * 官方文档:
 * - 模型总览: https://platform.stepfun.com/docs/zh/guides/models/stepaudio-2.5-tts
 * - 开发指南: https://platform.stepfun.com/docs/zh/guides/developer/tts
 */
class StepTTSProvider : TTSProvider<TTSProviderSetting.Step> {
    private val httpClient = OkHttpClient.Builder()
        // 一次性合成可能比较慢 (长文本 + 高质量模型), 给足读超时
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Step,
        request: TTSRequest
    ): Flow<AudioChunk> = flow {
        val requestBody = buildStepSpeechRequest(providerSetting, request)

        Log.i(TAG, "generateSpeech: model=${providerSetting.model} voice=${providerSetting.voice} format=${providerSetting.responseFormat}")

        val httpRequest = Request.Builder()
            .url(speechEndpoint(providerSetting.baseUrl, "/v1/audio/speech"))
            .addHeader("Authorization", "Bearer ${providerSetting.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/octet-stream")
            .post(requestBody.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(httpRequest).awaitAndUse { response ->
            if (!response.isSuccessful) {
                // 把错误响应体读出来方便排查 (4xx 通常返回 JSON 错误信息)
                val errorBody = runCatching { response.body?.string() }.getOrNull().orEmpty()
                throw Exception(
                    "Step TTS request failed: HTTP ${response.code} ${response.message}. body=$errorBody"
                )
            }

            val audioBytes = response.body?.bytes()
                ?: throw Exception("Step TTS returned empty body")

            if (audioBytes.isEmpty()) {
                throw Exception("Step TTS returned 0 bytes")
            }

            // StepFun 端的 format 字符串与 AudioFormat 枚举对齐
            val audioFormat = binarySpeechFormat(providerSetting.responseFormat)

            emit(
                AudioChunk(
                    data = audioBytes,
                    format = audioFormat,
                    sampleRate = providerSetting.sampleRate,
                    isLast = true,
                    metadata = mapOf(
                        "provider" to "step",
                        "model" to providerSetting.model,
                        "voice" to providerSetting.voice,
                        "responseFormat" to providerSetting.responseFormat,
                    )
                )
            )
        }
    }
}
