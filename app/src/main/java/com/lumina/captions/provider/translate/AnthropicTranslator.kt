package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Native Anthropic Messages API adapter (`/v1/messages`).
 * Uses structured outputs (`output_config.format`) when accepted, falling back to prompt-only
 * JSON when a model rejects it, and falls back to `Authorization: Bearer` on 401 because
 * Anthropic's docs currently describe both auth headers.
 */
class AnthropicTranslator(
    private val baseClient: OkHttpClient,
) : TranslationProvider {
    override val adapterId: String = Adapters.ANTHROPIC_CHAT

    private data class Attempt(val structured: Boolean, val bearerAuth: Boolean)

    override suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult {
        requireTranslationKey(config)
        if (request.items.isEmpty()) return TranslationResult(emptyList(), TokenUsage(0, 0))
        val prompt = TranslationPrompt.build(request)
        val attempts = listOf(
            Attempt(structured = true, bearerAuth = false),
            Attempt(structured = true, bearerAuth = true),
            Attempt(structured = false, bearerAuth = true),
            Attempt(structured = false, bearerAuth = false),
        )
        var firstError: ProviderException? = null
        for (attempt in attempts) {
            try {
                return callMessages(config, prompt, attempt)
            } catch (e: ProviderException) {
                if (firstError == null) firstError = e
                val retryableDifferent = (e.category == ErrorCategory.BAD_REQUEST && attempt.structured) ||
                    (e.category == ErrorCategory.AUTH && !attempt.bearerAuth)
                if (!retryableDifferent) throw e
            }
        }
        throw firstError ?: ProviderException(ErrorCategory.UNKNOWN, "Claude 请求失败")
    }

    private suspend fun callMessages(
        config: ProviderConfig,
        prompt: TranslationPrompt.Built,
        attempt: Attempt,
    ): TranslationResult {
        val body = buildJsonObject {
            put("model", config.model)
            put("max_tokens", 4096)
            put("temperature", 0.2)
            put("system", prompt.system)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt.user)
                })
            }
            if (attempt.structured) {
                putJsonObject("output_config") {
                    putJsonObject("format") {
                        put("type", "json_schema")
                        put("schema", GeminiTranslator.TRANSLATION_RESPONSE_SCHEMA)
                    }
                }
            }
        }
        val version = config.extra[ProviderTemplates.KEY_ANTHROPIC_VERSION]
            ?.takeIf { it.isNotBlank() } ?: ANTHROPIC_VERSION
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/v1/messages")
            .withCommonHeaders(config)
            .header("anthropic-version", version)
            .apply {
                if (attempt.bearerAuth) {
                    header("Authorization", "Bearer ${config.apiKey.trim()}")
                } else {
                    header("x-api-key", config.apiKey.trim())
                }
            }
            .post(jsonBody(LUMINA_JSON.encodeToString(JsonObject.serializer(), body)))
            .build()
        val client = baseClient.forProvider(config)
        val responseBody = withContext(Dispatchers.IO) {
            client.newCall(httpRequest).awaitResponse().use { it.bodyOrThrow() }
        }
        return parseMessageResponse(responseBody, prompt)
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        requireTranslationKey(config)
        val started = System.currentTimeMillis()
        return try {
            val models = listModels(config)
            ConnectionTestResult(
                ok = true,
                message = "连接成功，可用 Claude 模型 ${models.size} 个",
                models = models.take(80),
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            if (e.category == ErrorCategory.AUTH) {
                val bearerResult = runCatching { listModelsWithBearer(config) }.getOrNull()
                if (bearerResult != null) {
                    return ConnectionTestResult(
                        ok = true,
                        message = "连接成功（Authorization: Bearer 鉴权），可用模型 ${bearerResult.size} 个",
                        models = bearerResult.take(80),
                        latencyMs = System.currentTimeMillis() - started,
                    )
                }
            }
            ConnectionTestResult(false, e.message ?: "连接失败", latencyMs = System.currentTimeMillis() - started)
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> {
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/v1/models?limit=100")
            .withCommonHeaders(config)
            .header("x-api-key", config.apiKey.trim())
            .header("anthropic-version", anthropicVersion(config))
            .get()
            .build()
        return fetchModelList(config, httpRequest)
    }

    private suspend fun listModelsWithBearer(config: ProviderConfig): List<String> {
        val httpRequest = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/v1/models?limit=100")
            .withCommonHeaders(config)
            .header("Authorization", "Bearer ${config.apiKey.trim()}")
            .header("anthropic-version", anthropicVersion(config))
            .get()
            .build()
        return fetchModelList(config, httpRequest)
    }

    private suspend fun fetchModelList(config: ProviderConfig, request: Request): List<String> {
        val client = baseClient.forProvider(config)
        val body = withContext(Dispatchers.IO) {
            client.newCall(request).awaitResponse().use { it.bodyOrThrow() }
        }
        val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { el -> (el as? JsonObject)?.str("id") }.distinct().sorted()
    }

    private fun anthropicVersion(config: ProviderConfig): String =
        config.extra[ProviderTemplates.KEY_ANTHROPIC_VERSION]?.takeIf { it.isNotBlank() } ?: ANTHROPIC_VERSION

    companion object {
        const val ANTHROPIC_VERSION = "2026-10-21"

        fun parseMessageResponse(body: String, prompt: TranslationPrompt.Built): TranslationResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Claude 返回了非 JSON 内容")
            checkEmbeddedError(root)?.let { throw it }
            val contentBlocks = root["content"] as? JsonArray ?: JsonArray(emptyList())
            val content = contentBlocks.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                if (obj.str("type") == "text" || obj["type"] == null) obj.str("text") else null
            }.joinToString("").trim()
            val stopReason = root.str("stop_reason")
            if (stopReason == "max_tokens") {
                throw ProviderException(ErrorCategory.INVALID_RESPONSE, "Claude 响应被 max_tokens 截断，请减少批量或缩短上下文")
            }
            if (content.isEmpty()) {
                throw ProviderException(
                    ErrorCategory.INVALID_RESPONSE,
                    "Claude 返回了空文本" + if (!stopReason.isNullOrBlank()) "（stop_reason=$stopReason）" else "",
                )
            }
            val expectedIds = OpenAiCompatibleTranslator.expectedCueIds(prompt)
            val items = TranslationParser.parse(content, expectedIds)
            val usage = root["usage"] as? JsonObject
            val estimated = TokenUsage.estimate(prompt.system + prompt.user, items.joinToString("\n") { it.text })
            return TranslationResult(
                items = items,
                usage = TokenUsage(
                    inputTokens = usage?.int("input_tokens")?.takeIf { it > 0 } ?: estimated.inputTokens,
                    outputTokens = usage?.int("output_tokens")?.takeIf { it > 0 } ?: estimated.outputTokens,
                ),
            )
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    }
}
