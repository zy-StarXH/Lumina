package com.lumina.captions.provider.asr

import android.util.Base64
import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.awaitResponse
import com.lumina.captions.provider.bodyOrThrow
import com.lumina.captions.provider.checkEmbeddedError
import com.lumina.captions.provider.forProvider
import com.lumina.captions.provider.jsonBody
import com.lumina.captions.provider.parseOpenAiModelIds
import com.lumina.captions.provider.withCommonHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Aliyun Bailian / DashScope `qwen3-asr-flash` via the OpenAI-compatible chat endpoint.
 * The audio is sent as a base64 data URI in a user message; the model returns plain text
 * (no timestamps), so a single segment spanning the chunk is produced.
 * Limits: audio <= 10 MB and <= 5 minutes per request — our 25 s WAV chunks are well inside both.
 */
class AliyunQwenAsrProvider(
    private val baseClient: OkHttpClient,
) : AsrProvider {
    override val adapterId: String = Adapters.ALIYUN_QWEN_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        requireApiKey(config)
        val audio = request.audioFile.readBytes()
        if (audio.isEmpty()) throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件为空")
        if (audio.size > 9_500_000) throw ProviderException(ErrorCategory.BAD_REQUEST, "音频超过约 10 MB，请缩短分段长度")
        val dataUri = "data:audio/wav;base64," + Base64.encodeToString(audio, Base64.NO_WRAP)
        val body = buildJsonObject {
            put("model", config.model.ifBlank { "qwen3-asr-flash" })
            put("stream", false)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        add(buildJsonObject {
                            put("type", "input_audio")
                            putJsonObject("input_audio") {
                                put("data", dataUri)
                            }
                        })
                    }
                })
            }
            putJsonObject("asr_options") {
                put("enable_itn", true)
            }
        }
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/chat/completions")
            .withCommonHeaders(config)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .post(jsonBody(LUMINA_JSON.encodeToString(JsonObject.serializer(), body)))
            .build()
        val client = baseClient.forProvider(config)
        val responseBody = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        return parseResponse(responseBody, request)
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        requireApiKey(config)
        val started = System.currentTimeMillis()
        return try {
            val models = listModels(config)
            ConnectionTestResult(
                ok = true,
                message = "连接成功，可用模型 ${models.size} 个（请确认包含 ${config.model}）",
                models = models,
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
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
        fun parseResponse(body: String, request: AsrRequest): AsrResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Qwen-ASR 返回了非 JSON 内容")
            checkEmbeddedError(root)?.let { throw it }
            val firstChoice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            val message = (firstChoice?.get("message") as? JsonObject)
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Qwen-ASR 响应缺少 choices")
            val content = when (val raw = message["content"]) {
                is JsonPrimitive -> raw.contentOrNull.orEmpty()
                is JsonArray -> raw.mapNotNull { el ->
                    (el as? JsonObject)?.let { obj -> (obj["text"] as? JsonPrimitive)?.contentOrNull }
                        ?: (el as? JsonPrimitive)?.contentOrNull
                }.joinToString("")
                else -> ""
            }.trim()
            val durationMs = request.durationMs.coerceAtLeast(0L)
            val segments = if (content.isNotEmpty() && durationMs > 0) {
                listOf(AsrSegment(0L, durationMs, content))
            } else {
                emptyList()
            }
            return AsrResult(segments, request.languageCode.takeIf { it != "auto" }, durationMs.takeIf { it > 0 })
        }
    }
}
