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
import com.lumina.captions.provider.jsonBody
import com.lumina.captions.provider.withCommonHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

/**
 * Azure AI Speech "fast transcription" REST adapter.
 * Endpoint: POST {endpoint}/speechtotext/transcriptions:transcribe?api-version=2024-11-15
 * Multipart parts: `definition` (locales, channels, profanity filter) and `audio`.
 */
class AzureFastAsrProvider(
    private val baseClient: OkHttpClient,
) : AsrProvider {
    override val adapterId: String = Adapters.AZURE_FAST_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        requireApiKey(config)
        if (request.audioFile.length() == 0L) {
            throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件为空")
        }
        val locales: List<String> = if (request.languageCode == "auto") {
            // An empty list asks Fast Transcription's multilingual model to auto-detect.
            emptyList()
        } else {
            val lang = Languages.byCode(request.languageCode)
            listOf(lang.azureLocale ?: lang.code)
        }
        val definition = buildJsonObject {
            putJsonArray("locales") { locales.forEach { add(JsonPrimitive(it)) } }
            put("profanityFilterMode", "None")
            putJsonArray("channels") { add(JsonPrimitive(0)) }
        }
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "definition",
                null,
                jsonBody(LUMINA_JSON.encodeToString(JsonObject.serializer(), definition)),
            )
            .addFormDataPart(
                "audio",
                request.audioFile.name.ifBlank { "audio.wav" },
                request.audioFile.asRequestBody(WAV_MEDIA_TYPE),
            )
            .build()
        val apiVersion = config.extra[ProviderTemplates.KEY_API_VERSION]?.takeIf { it.isNotBlank() } ?: API_VERSION
        val url = (config.baseUrl.trimEnd('/') + "/speechtotext/transcriptions:transcribe").toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("api-version", apiVersion)
            ?.build()
            ?: throw ProviderException(ErrorCategory.CONFIG, "Azure Speech Base URL 不合法")
        val httpRequest = Request.Builder()
            .url(url)
            .withCommonHeaders(config)
            .header("Ocp-Apim-Subscription-Key", config.apiKey.trim())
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
        // Fast transcription does not expose a lightweight auth probe; a tiny silent WAV is
        // transcribed instead. A 400 mentioning audio/no speech still proves auth succeeded.
        val probe = MockAsrProvider.silentRequest()
        return try {
            transcribe(config, probe)
            ConnectionTestResult(
                ok = true,
                message = "连接成功（已通过 0.2 秒静音样本验证鉴权与接口）",
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            if (e.category == ErrorCategory.BAD_REQUEST) {
                ConnectionTestResult(
                    ok = true,
                    message = "服务已响应，鉴权通过（静音样本未被转写：${e.message?.take(60)}）",
                    latencyMs = System.currentTimeMillis() - started,
                )
            } else {
                ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
            }
        } finally {
            runCatching { probe.audioFile.delete() }
        }
    }

    companion object {
        const val API_VERSION = "2025-10-15"

        fun parseResponse(body: String, request: AsrRequest): AsrResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Azure Speech 返回了非 JSON 内容")
            val durationMs = root.lng("durationMilliseconds") ?: request.durationMs.takeIf { it > 0 } ?: 0L
            var detectedLocale: String? = null
            val segments = mutableListOf<AsrSegment>()
            (root["phrases"] as? JsonArray)?.forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                detectedLocale = detectedLocale ?: obj.str("locale")
                val text = obj.str("text")?.trim().orEmpty()
                if (text.isEmpty()) return@forEach
                val start = (obj.lng("offsetMilliseconds") ?: 0L).coerceAtLeast(0L)
                val duration = (obj.lng("durationMilliseconds") ?: 1000L).coerceAtLeast(120L)
                segments += AsrSegment(start, start + duration, text)
            }
            if (segments.isEmpty()) {
                val combined = (root["combinedPhrases"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonObject)?.str("text")?.trim()?.takeIf { t -> t.isNotEmpty() } }
                    ?.joinToString(" ")
                    .orEmpty()
                if (combined.isNotEmpty() && durationMs > 0) {
                    segments += AsrSegment(0L, durationMs, combined)
                }
            }
            val maxEnd = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
            val normalized = segments.sortedBy { it.startMs }.map { seg ->
                val start = seg.startMs.coerceIn(0L, (maxEnd - 120L).coerceAtLeast(0L))
                val end = seg.endMs.coerceIn(start + 120L, maxEnd.coerceAtLeast(start + 120L))
                seg.copy(startMs = start, endMs = end)
            }
            return AsrResult(normalized, detectedLocale, durationMs.takeIf { it > 0 })
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.lng(key: String): Long? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
    }
}
