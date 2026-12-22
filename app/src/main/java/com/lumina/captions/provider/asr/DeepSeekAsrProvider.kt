package com.lumina.captions.provider.asr

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.WAV_MEDIA_TYPE
import com.lumina.captions.provider.awaitResponse
import com.lumina.captions.provider.bodyOrThrow
import com.lumina.captions.provider.checkEmbeddedError
import com.lumina.captions.provider.forProvider
import com.lumina.captions.provider.withCommonHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * DeepSeek Speech-to-Text adapter: `POST https://api.deepseek.com/v1/tools/asr`.
 *
 * Official constraints (docs verified 2026-12-22):
 *  - multipart/form-data with a single `file` field; no model, language, or response_format fields
 *  - 16-bit PCM WAV (8/16/22.05/24/32/44.1/48 kHz, mono/stereo) or Ogg Opus
 *  - at most 8 MiB and 120 seconds per request; non-streaming, whole-file transcription
 *  - language is auto-detected and not returned; response is {request_id, text, duration_ms}
 *  - no timestamps, so one segment spanning the chunk duration is produced (aligned by chunk)
 *
 * Our video chunks are 16 kHz mono PCM16 WAV (default 25 s, max 60 s) and realtime chunks are
 * ≤9.5 s, all well inside the limits.
 */
class DeepSeekAsrProvider(
    private val baseClient: OkHttpClient,
) : AsrProvider {
    override val adapterId: String = Adapters.DEEPSEEK_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        requireApiKey(config)
        val file = request.audioFile
        if (!file.exists() || file.length() == 0L) {
            throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件不存在或为空")
        }
        if (file.length() > MAX_FILE_BYTES) {
            throw ProviderException(
                ErrorCategory.BAD_REQUEST,
                "DeepSeek ASR 单文件最大 8 MiB，请缩短音频分段长度（当前 ${file.length() / 1024} KB）",
            )
        }
        if (request.durationMs > MAX_DURATION_MS) {
            throw ProviderException(
                ErrorCategory.BAD_REQUEST,
                "DeepSeek ASR 单次音频最长 120 秒，请将分段长度设为不超过 120 秒",
            )
        }
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                file.name.ifBlank { "audio.wav" },
                file.asRequestBody(WAV_MEDIA_TYPE),
            )
            .build()
        val httpRequest = Request.Builder()
            .url(asrUrl(config.baseUrl))
            .withCommonHeaders(config)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .post(multipart)
            .build()
        val client = baseClient.forProvider(config)
        val body = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        return parseResponse(body, request)
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        requireApiKey(config)
        val started = System.currentTimeMillis()
        // DeepSeek has no list endpoint specific to ASR; validate the key and ASR route with a
        // 0.2 s silent WAV (the live API returns 200 with empty text for silence).
        val probe = MockAsrProvider.silentRequest()
        return try {
            transcribe(config, probe)
            ConnectionTestResult(
                ok = true,
                message = "连接成功（已通过 0.2 秒静音样本验证 DeepSeek ASR 鉴权与接口）",
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
        } finally {
            runCatching { probe.audioFile.delete() }
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> = emptyList()

    companion object {
        const val MAX_FILE_BYTES: Long = 8L * 1024L * 1024L
        const val MAX_DURATION_MS: Long = 120_000L

        /** Accepts `https://api.deepseek.com`, `.../v1`, or the full `/v1/tools/asr` URL. */
        fun asrUrl(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            return when {
                base.endsWith("/v1/tools/asr") -> base
                base.endsWith("/v1") -> "$base/tools/asr"
                else -> "$base/v1/tools/asr"
            }
        }

        fun parseResponse(body: String, request: AsrRequest): AsrResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "DeepSeek ASR 返回了非 JSON 内容")
            checkEmbeddedError(root)?.let { throw it }
            val text = (root["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val durationMs = (root["duration_ms"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?: request.durationMs.takeIf { it > 0 }
                ?: 1L
            val segments = if (text.isEmpty()) {
                // Silence or non-speech audio legitimately returns 200 with an empty transcript.
                emptyList()
            } else {
                listOf(AsrSegment(startMs = 0L, endMs = durationMs.coerceAtLeast(120L), text = text))
            }
            return AsrResult(
                segments = segments,
                // DeepSeek auto-detects language but does not return it in the response.
                detectedLanguage = request.languageCode.takeIf { it != "auto" },
                durationMs = durationMs,
            )
        }
    }
}
