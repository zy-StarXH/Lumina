package com.lumina.captions.provider.asr

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.WAV_MEDIA_TYPE
import com.lumina.captions.provider.awaitResponse
import com.lumina.captions.provider.bodyOrThrow
import com.lumina.captions.provider.forProvider
import com.lumina.captions.provider.parseOpenAiModelIds
import com.lumina.captions.provider.withCommonHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * OpenAI-compatible `/audio/transcriptions` adapter.
 * Covers OpenAI Whisper/gpt-transcribe, Groq Whisper, SiliconFlow and custom gateways.
 *
 * Compatibility ladder: if a provider rejects optional parameters (SiliconFlow only documents
 * file + model, some gateways reject verbose_json), retry with a minimal form automatically.
 */
class OpenAiCompatibleAsrProvider(
    private val baseClient: OkHttpClient,
) : AsrProvider {
    override val adapterId: String = Adapters.OPENAI_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        requireApiKey(config)
        val configuredFormat = config.extra[ProviderTemplates.KEY_RESPONSE_FORMAT]
            ?.takeIf { it.isNotBlank() } ?: "verbose_json"
        val configuredGranularity = config.extra[ProviderTemplates.KEY_TIMESTAMP_GRANULARITIES]
            ?.toBooleanStrictOrNull() ?: (configuredFormat == "verbose_json")
        val minimalOnly = config.extra[ProviderTemplates.KEY_MINIMAL_FIELDS]
            ?.toBooleanStrictOrNull() ?: false
        val language = Languages.byCode(request.languageCode)
        val prompt = (request.prompt?.takeIf { it.isNotBlank() } ?: config.prompt.takeIf { it.isNotBlank() })
            ?.take(600)

        val firstOptions = if (minimalOnly) {
            // SiliconFlow only documents `file` + `model`; send nothing else.
            RequestOptions("none", false, includeLanguage = false, includePrompt = false, includeExtras = false)
        } else {
            RequestOptions(
                responseFormat = configuredFormat,
                timestampGranularity = configuredGranularity && configuredFormat == "verbose_json",
                includeLanguage = true,
                includePrompt = true,
                includeExtras = true,
            )
        }
        return try {
            callTranscription(config, request, language.whisperCode, prompt, firstOptions)
        } catch (first: ProviderException) {
            if (first.category != ErrorCategory.BAD_REQUEST) throw first
            if (firstOptions == RequestOptions("none", false, false, false, false)) throw first
            // Fallback to the most widely accepted shape: file + model + response_format=json + language.
            try {
                callTranscription(
                    config, request, language.whisperCode, prompt = null,
                    RequestOptions("json", false, includeLanguage = true, includePrompt = false, includeExtras = false),
                )
            } catch (_: ProviderException) {
                // If even language is rejected, try file + model + response_format only.
                try {
                    callTranscription(
                        config, request, whisperCode = null, prompt = null,
                        RequestOptions("json", false, includeLanguage = false, includePrompt = false, includeExtras = false),
                    )
                } catch (_: ProviderException) {
                    throw first
                }
            }
        }
    }

    private data class RequestOptions(
        val responseFormat: String,
        val timestampGranularity: Boolean,
        val includeLanguage: Boolean,
        val includePrompt: Boolean,
        val includeExtras: Boolean,
    )

    private suspend fun callTranscription(
        config: ProviderConfig,
        request: AsrRequest,
        whisperCode: String?,
        prompt: String?,
        options: RequestOptions,
    ): AsrResult {
        if (!request.audioFile.exists() || request.audioFile.length() == 0L) {
            throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件不存在或为空")
        }
        val url = config.baseUrl.trimEnd('/') + "/audio/transcriptions"
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                request.audioFile.name.ifBlank { "audio.wav" },
                request.audioFile.asRequestBody(WAV_MEDIA_TYPE),
            )
            .addFormDataPart("model", config.model)
            .apply {
                if (options.includeExtras) {
                    addFormDataPart("response_format", options.responseFormat)
                    addFormDataPart("temperature", "0")
                } else if (options.responseFormat != "none") {
                    addFormDataPart("response_format", options.responseFormat)
                }
                if (options.includeLanguage && request.languageCode != "auto" && whisperCode != null) {
                    addFormDataPart("language", whisperCode)
                }
                if (options.includePrompt && !prompt.isNullOrBlank()) {
                    addFormDataPart("prompt", prompt)
                }
                if (options.includeExtras && options.timestampGranularity) {
                    addFormDataPart("timestamp_granularities[]", "segment")
                }
            }
            .build()
        val httpRequest = Request.Builder()
            .url(url)
            .withCommonHeaders(config)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .post(multipart)
            .build()
        val client = baseClient.forProvider(config)
        val body = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        return parseTranscription(body, request.durationMs, request.languageCode)
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        requireApiKey(config)
        val started = System.currentTimeMillis()
        return try {
            val models = listModels(config)
            ConnectionTestResult(
                ok = true,
                message = if (models.isEmpty()) "连接成功" else "连接成功，可用模型 ${models.size} 个",
                models = models,
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            if (e.httpCode == 404) {
                ConnectionTestResult(
                    ok = false,
                    message = "服务可达，但该服务未提供 /models 接口；请保存后实际识别一次以确认配置",
                    latencyMs = System.currentTimeMillis() - started,
                )
            } else {
                ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
            }
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> {
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/models")
            .withCommonHeaders(config)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .get()
            .build()
        val client = baseClient.forProvider(config)
        val body = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        return parseOpenAiModelIds(body)
    }

    companion object {
        /**
         * Parses verbose_json (segments), plain json ({text}) and equivalent shapes.
         * When timestamps are absent, the single returned segment spans the whole chunk.
         */
        fun parseTranscription(body: String, durationMs: Long, requestedLanguage: String): AsrResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "语音识别返回了非 JSON 内容")
            if (root.containsKey("error") && root["error"] != null) {
                val msg = (root["error"] as? JsonObject)?.string("message")
                    ?: (root["error"] as? JsonPrimitive)?.contentOrNull
                throw ProviderException(ErrorCategory.UNKNOWN, "语音识别服务返回错误：${msg?.take(160) ?: "未知错误"}")
            }
            val language = root.string("language") ?: requestedLanguage.takeIf { it != "auto" }
            val reportedDurationMs = root.double("duration")?.let { (it * 1000).toLong() }
                ?.takeIf { it > 0 } ?: durationMs.takeIf { it > 0 } ?: 0L

            val segments = mutableListOf<AsrSegment>()
            (root["segments"] as? JsonArray)?.forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                val text = obj.string("text")?.trim().orEmpty()
                if (text.isEmpty()) return@forEach
                val start = ((obj.double("start") ?: 0.0) * 1000).toLong().coerceAtLeast(0L)
                var end = ((obj.double("end") ?: ((obj.double("start") ?: 0.0) + 1.0)) * 1000).toLong()
                end = end.coerceAtLeast(start + 120L)
                segments += AsrSegment(start, end, text)
            }

            if (segments.isNotEmpty()) {
                val maxEnd = if (reportedDurationMs > 0) reportedDurationMs else Long.MAX_VALUE
                val normalized = segments.sortedBy { it.startMs }.map { seg ->
                    val start = seg.startMs.coerceIn(0L, (maxEnd - 120L).coerceAtLeast(0L))
                    val end = seg.endMs.coerceIn(start + 120L, maxEnd.coerceAtLeast(start + 120L))
                    seg.copy(startMs = start, endMs = end)
                }
                return AsrResult(normalized, language, reportedDurationMs.takeIf { it > 0 })
            }

            val plainText = root.string("text")?.trim().orEmpty()
            val single = if (plainText.isNotEmpty() && reportedDurationMs > 0) {
                listOf(AsrSegment(0L, reportedDurationMs, plainText))
            } else {
                emptyList()
            }
            return AsrResult(single, language, reportedDurationMs.takeIf { it > 0 })
        }

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.double(key: String): Double? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
    }
}
