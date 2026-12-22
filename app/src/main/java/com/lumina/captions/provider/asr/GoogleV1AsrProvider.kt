package com.lumina.captions.provider.asr

import android.util.Base64
import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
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
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Google Cloud Speech-to-Text v1 synchronous recognize using an API key.
 * Uses LINEAR16 / 16 kHz mono chunks (<= 30 s per request from our extractor).
 */
class GoogleV1AsrProvider(
    private val baseClient: OkHttpClient,
) : AsrProvider {
    override val adapterId: String = Adapters.GOOGLE_V1_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        requireApiKey(config)
        if (request.languageCode == "auto") {
            throw ProviderException(
                ErrorCategory.CONFIG,
                "Google Cloud Speech v1 不支持自动检测，请在源语言中明确选择语言",
            )
        }
        val lang = Languages.byCode(request.languageCode)
        val languageCode = lang.googleCode ?: lang.code
        val audioBytes = request.audioFile.readBytes()
        if (audioBytes.isEmpty()) throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件为空")
        val payload = buildJsonObject {
            putJsonObject("config") {
                put("encoding", "LINEAR16")
                put("sampleRateHertz", 16000)
                put("languageCode", languageCode)
                put("enableAutomaticPunctuation", true)
                put("enableWordTimeOffsets", true)
                put("audioChannelCount", 1)
                if (config.model.isNotBlank()) put("model", config.model)
                if (config.prompt.isNotBlank()) put("speechContexts", kotlinx.serialization.json.JsonArray(listOf(
                    buildJsonObject {
                        putJsonArray("phrases") { add(JsonPrimitive(config.prompt.take(500))) }
                    }
                )))
            }
            putJsonObject("audio") {
                put("content", Base64.encodeToString(audioBytes, Base64.NO_WRAP))
            }
        }
        val url = (config.baseUrl.trimEnd('/') + "/v1/speech:recognize").toHttpUrlOrNull()
            ?: throw ProviderException(ErrorCategory.CONFIG, "Google Speech Base URL 不合法")
        val httpRequest = Request.Builder()
            .url(url)
            .withCommonHeaders(config)
            // Header auth keeps the key out of URLs, proxies and logs.
            .header("x-goog-api-key", config.apiKey.trim())
            .post(jsonBody(LUMINA_JSON.encodeToString(JsonObject.serializer(), payload)))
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
        return try {
            val url = (config.baseUrl.trimEnd('/') + "/v1/operations").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("pageSize", "1")
                ?.build()
                ?: throw ProviderException(ErrorCategory.CONFIG, "Google Speech Base URL 不合法")
            val httpRequest = Request.Builder()
                .url(url)
                .withCommonHeaders(config)
                .header("x-goog-api-key", config.apiKey.trim())
                .get()
                .build()
            val client = baseClient.forProvider(config)
            withContext(Dispatchers.IO) {
                client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
            }
            ConnectionTestResult(
                ok = true,
                message = "连接成功，API Key 可访问 Speech-to-Text v1",
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
        }
    }

    companion object {
        fun parseResponse(body: String, request: AsrRequest): AsrResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Google Speech 返回了非 JSON 内容")
            val results = root["results"] as? JsonArray ?: JsonArray(emptyList())
            val totalDuration = request.durationMs.takeIf { it > 0 } ?: 0L
            val raw = mutableListOf<Pair<Long?, String>>()
            var detectedLanguage: String? = null
            results.forEach { element ->
                val obj = element as? JsonObject ?: return@forEach
                obj.str("languageCode")?.let { detectedLanguage = it }
                val alt = (obj["alternatives"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@forEach
                val transcript = alt.str("transcript")?.trim().orEmpty()
                if (transcript.isEmpty()) return@forEach
                val endMs = parseTimeOffset(obj.str("resultEndTime"))
                    ?: parseTimeOffset(obj.str("resultEndOffset"))
                raw += endMs to transcript
            }
            if (raw.isEmpty()) {
                return AsrResult(emptyList(), detectedLanguage ?: request.languageCode.takeIf { it != "auto" }, totalDuration.takeIf { it > 0 })
            }
            val segments = mutableListOf<AsrSegment>()
            var cursor = 0L
            raw.forEachIndexed { index, (reportedEnd, text) ->
                val fallbackEnd = if (totalDuration > 0) {
                    totalDuration * (index + 1) / raw.size
                } else {
                    cursor + 1200L
                }
                val end = (reportedEnd ?: fallbackEnd).coerceAtLeast(cursor + 120L)
                val start = cursor.coerceAtMost(end - 120L).coerceAtLeast(0L)
                segments += AsrSegment(start, end, text)
                cursor = end
            }
            val maxEnd = if (totalDuration > 0) maxOf(totalDuration, segments.last().endMs) else segments.last().endMs
            return AsrResult(
                segments = segments,
                detectedLanguage = detectedLanguage ?: request.languageCode.takeIf { it != "auto" },
                durationMs = maxEnd.takeIf { it > 0 },
            )
        }

        /** Parses protobuf Duration JSON strings such as "1.250s". */
        private fun parseTimeOffset(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            val seconds = raw.removeSuffix("s").toDoubleOrNull() ?: return null
            return (seconds * 1000).toLong().coerceAtLeast(0L)
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    }
}
