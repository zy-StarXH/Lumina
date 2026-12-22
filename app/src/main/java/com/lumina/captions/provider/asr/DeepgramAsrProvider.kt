package com.lumina.captions.provider.asr

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.WAV_MEDIA_TYPE
import com.lumina.captions.provider.awaitResponse
import com.lumina.captions.provider.bodyOrThrow
import com.lumina.captions.provider.forProvider
import com.lumina.captions.provider.withCommonHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileNotFoundException

/** Deepgram pre-recorded `/v1/listen` adapter (raw audio body, Token auth). */
class DeepgramAsrProvider(
    private val baseClient: OkHttpClient,
) : AsrProvider {
    override val adapterId: String = Adapters.DEEPGRAM_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        requireApiKey(config)
        val audio = try {
            request.audioFile.readBytes()
        } catch (e: FileNotFoundException) {
            throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件不存在")
        }
        if (audio.isEmpty()) throw ProviderException(ErrorCategory.BAD_REQUEST, "音频文件为空")
        val lang = Languages.byCode(request.languageCode)
        val baseUrl = (config.baseUrl.trimEnd('/') + "/v1/listen").toHttpUrlOrNull()
            ?: throw ProviderException(ErrorCategory.CONFIG, "Deepgram Base URL 不合法")
        val url = baseUrl.newBuilder()
            .addQueryParameter("model", config.model)
            .addQueryParameter("smart_format", "true")
            .addQueryParameter("punctuate", "true")
            .addQueryParameter("utterances", "true")
            .apply {
                if (request.languageCode == "auto") {
                    // Nova-3 multilingual auto mode. Falls back cleanly if a user selects a specific language.
                    addQueryParameter("language", "multi")
                } else {
                    addQueryParameter("language", lang.deepgramCode ?: lang.code)
                }
            }
            .build()
        val httpRequest = Request.Builder()
            .url(url)
            .withCommonHeaders(config)
            .header("Authorization", "Token ${config.apiKey.trim()}")
            .post(audio.toRequestBody(WAV_MEDIA_TYPE))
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
            val httpRequest = Request.Builder()
                .url(config.baseUrl.trimEnd('/') + "/v1/projects")
                .withCommonHeaders(config)
                .header("Authorization", "Token ${config.apiKey.trim()}")
                .get()
                .build()
            val client = baseClient.forProvider(config)
            val body = withContext(Dispatchers.IO) {
                client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
            }
            val projects = runCatching {
                (LUMINA_JSON.parseToJsonElement(body) as? JsonObject)?.get("projects") as? JsonArray
            }.getOrNull()?.size ?: 0
            ConnectionTestResult(
                ok = true,
                message = "连接成功" + if (projects > 0) "，可访问 $projects 个项目" else "",
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> {
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/v1/models")
            .withCommonHeaders(config)
            .header("Authorization", "Token ${config.apiKey.trim()}")
            .get()
            .build()
        val client = baseClient.forProvider(config)
        val body = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val stt = (root["stt"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: return emptyList()
        return stt.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            obj.str("canonical_name") ?: obj.str("name") ?: obj.str("id")
        }.distinct().sorted()
    }

    companion object {
        fun parseResponse(body: String, request: AsrRequest): AsrResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Deepgram 返回了非 JSON 内容")
            val results = root["results"] as? JsonObject
            val metadata = root["metadata"] as? JsonObject
            val durationMs = metadata?.dbl("duration")?.let { (it * 1000).toLong() }
                ?.takeIf { it > 0 } ?: request.durationMs.takeIf { it > 0 } ?: 0L
            val channel = (results?.get("channels") as? JsonArray)?.firstOrNull() as? JsonObject
            val alternative = (channel?.get("alternatives") as? JsonArray)?.firstOrNull() as? JsonObject
            val detectedLanguage = channel?.str("detected_language") ?: root.str("language")

            val segments = mutableListOf<AsrSegment>()
            ((results?.get("utterances") as? JsonArray) ?: (root["utterances"] as? JsonArray))?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val transcript = obj.str("transcript")?.trim().orEmpty()
                if (transcript.isEmpty()) return@forEach
                val start = ((obj.dbl("start") ?: 0.0) * 1000).toLong().coerceAtLeast(0L)
                val end = ((obj.dbl("end") ?: 0.0) * 1000).toLong().coerceAtLeast(start + 120L)
                segments += AsrSegment(start, end, transcript)
            }

            if (segments.isEmpty()) {
                val words = (alternative?.get("words") as? JsonArray) ?: JsonArray(emptyList())
                var buffer = StringBuilder()
                var segStart = 0L
                var segEnd = 0L
                var lastEndSec = 0.0
                fun flush() {
                    val text = buffer.toString().trim()
                    if (text.isNotEmpty()) {
                        segments += AsrSegment(
                            segStart,
                            (segEnd.coerceAtLeast(segStart + 120L)),
                            text,
                        )
                    }
                    buffer = StringBuilder()
                }
                words.forEach { el ->
                    val obj = el as? JsonObject ?: return@forEach
                    val word = obj.str("punctuated_word") ?: obj.str("word") ?: return@forEach
                    val startSec = obj.dbl("start") ?: lastEndSec
                    val endSec = obj.dbl("end") ?: startSec
                    val startsNew = buffer.isNotEmpty() && (startSec - lastEndSec > 0.9 || buffer.length > 90)
                    if (startsNew) flush()
                    if (buffer.isEmpty()) segStart = (startSec * 1000).toLong()
                    val leadingPunctuation = word.isNotEmpty() && word[0] in ",.!?，。！？、；："
                    if (buffer.isNotEmpty() && !leadingPunctuation) buffer.append(' ')
                    buffer.append(word)
                    segEnd = (endSec * 1000).toLong()
                    lastEndSec = endSec
                }
                flush()
            }

            val fallbackText = alternative?.str("transcript")?.trim().orEmpty()
            if (segments.isEmpty() && fallbackText.isNotEmpty() && durationMs > 0) {
                val end = durationMs.coerceAtLeast(500L)
                segments += AsrSegment(0L, end, fallbackText)
            }
            val maxEnd = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
            val normalized = segments.sortedBy { it.startMs }.map { seg ->
                val start = seg.startMs.coerceIn(0L, (maxEnd - 120L).coerceAtLeast(0L))
                val end = seg.endMs.coerceIn(start + 120L, maxEnd.coerceAtLeast(start + 120L))
                seg.copy(startMs = start, endMs = end)
            }
            return AsrResult(normalized, detectedLanguage, durationMs.takeIf { it > 0 })
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.dbl(key: String): Double? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
    }
}
