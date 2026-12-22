package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.Adapters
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

/** Native Google Gemini `generateContent` adapter. */
class GeminiTranslator(
    private val baseClient: OkHttpClient,
) : TranslationProvider {
    override val adapterId: String = Adapters.GEMINI_CHAT

    override suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult {
        requireTranslationKey(config)
        if (request.items.isEmpty()) return TranslationResult(emptyList(), TokenUsage(0, 0))
        val prompt = TranslationPrompt.build(request)
        return try {
            callGenerate(config, prompt, jsonMime = true)
        } catch (first: ProviderException) {
            if (first.category == ErrorCategory.BAD_REQUEST) {
                try {
                    callGenerate(config, prompt, jsonMime = false)
                } catch (_: ProviderException) {
                    throw first
                }
            } else {
                throw first
            }
        }
    }

    private suspend fun callGenerate(
        config: ProviderConfig,
        prompt: TranslationPrompt.Built,
        jsonMime: Boolean,
    ): TranslationResult {
        val model = config.model.trim().removePrefix("models/")
        val url = config.baseUrl.trimEnd('/') + "/v1beta/models/$model:generateContent"
        val body = buildJsonObject {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", prompt.system) })
                }
            }
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        add(buildJsonObject { put("text", prompt.user) })
                    }
                })
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.2)
                put("maxOutputTokens", 4096)
                if (jsonMime) {
                    put("responseMimeType", "application/json")
                    put("responseJsonSchema", TRANSLATION_RESPONSE_SCHEMA)
                }
            }
        }
        val httpRequest = Request.Builder()
            .url(url)
            .withCommonHeaders(config)
            .header("x-goog-api-key", config.apiKey.trim())
            .post(jsonBody(LUMINA_JSON.encodeToString(JsonObject.serializer(), body)))
            .build()
        val client = baseClient.forProvider(config)
        val responseBody = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        return parseGenerateResponse(responseBody, prompt)
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        requireTranslationKey(config)
        val started = System.currentTimeMillis()
        return try {
            val models = listModels(config)
            ConnectionTestResult(
                ok = true,
                message = "连接成功，可用 Gemini 模型 ${models.size} 个",
                models = models.take(80),
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> {
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/v1beta/models?pageSize=1000")
            .withCommonHeaders(config)
            .header("x-goog-api-key", config.apiKey.trim())
            .get()
            .build()
        val client = baseClient.forProvider(config)
        val body = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val models = root["models"] as? JsonArray ?: return emptyList()
        return models.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            if (methods != null && methods.isNotEmpty() && "generateContent" !in methods) return@mapNotNull null
            obj.str("name")?.removePrefix("models/")
        }.distinct().sorted()
    }

    companion object {
        /** JSON schema shared with Gemini's `responseJsonSchema` to keep ids and shape stable. */
        val TRANSLATION_RESPONSE_SCHEMA: JsonObject = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("translations") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("id") { put("type", "integer") }
                            putJsonObject("text") { put("type", "string") }
                        }
                        putJsonArray("required") {
                            add(JsonPrimitive("id"))
                            add(JsonPrimitive("text"))
                        }
                    }
                }
            }
            putJsonArray("required") { add(JsonPrimitive("translations")) }
        }

        fun parseGenerateResponse(body: String, prompt: TranslationPrompt.Built): TranslationResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Gemini 返回了非 JSON 内容")
            checkEmbeddedError(root)?.let { throw it }
            val candidates = root["candidates"] as? JsonArray
            val first = candidates?.firstOrNull() as? JsonObject
            if (first == null) {
                val block = ((root["promptFeedback"] as? JsonObject)?.get("blockReason") as? JsonPrimitive)?.contentOrNull
                val finish = ((root["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
                throw ProviderException(
                    ErrorCategory.INVALID_RESPONSE,
                    "Gemini 未返回候选内容" + listOfNotNull(block?.let { "（blockReason=$it）" }, finish).joinToString(" "),
                )
            }
            if (first.str("finishReason") == "MAX_TOKENS") {
                throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Gemini 输出达到 maxOutputTokens 上限被截断")
            }
            val parts = (first["content"] as? JsonObject)?.get("parts") as? JsonArray ?: JsonArray(emptyList())
            val textParts = parts.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val thought = (obj["thought"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false
                if (thought) null else obj.str("text")
            }
            val content = (if (textParts.any { it.isNotBlank() }) textParts else parts.mapNotNull { (it as? JsonObject)?.str("text") })
                .joinToString("").trim()
            if (content.isEmpty()) {
                val finishReason = first.str("finishReason")
                throw ProviderException(
                    ErrorCategory.INVALID_RESPONSE,
                    "Gemini 返回了空文本" + if (!finishReason.isNullOrBlank()) "（finishReason=$finishReason）" else "",
                )
            }
            val expectedIds = OpenAiCompatibleTranslator.expectedCueIds(prompt)
            val items = TranslationParser.parse(content, expectedIds)
            val usage = root["usageMetadata"] as? JsonObject
            val estimated = TokenUsage.estimate(prompt.system + prompt.user, items.joinToString("\n") { it.text })
            return TranslationResult(
                items = items,
                usage = TokenUsage(
                    inputTokens = usage?.int("promptTokenCount")?.takeIf { it > 0 } ?: estimated.inputTokens,
                    outputTokens = usage?.int("candidatesTokenCount")?.takeIf { it > 0 } ?: estimated.outputTokens,
                ),
            )
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    }
}
