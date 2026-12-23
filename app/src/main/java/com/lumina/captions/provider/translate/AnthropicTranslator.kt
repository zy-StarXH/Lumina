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

    override suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult =
        translateRecursive(config, request, allowBoost = true)

    /**
     * Large batches or verbose scripts can exceed the per-request output budget even after
     * raising max_tokens. When Claude reports `stop_reason=max_tokens`, split the cue list in
     * half and translate each part (right half receives the left half as fresh context), so a
     * long video task keeps its translation checkpoint instead of failing outright.
     */
    private suspend fun translateRecursive(
        config: ProviderConfig,
        request: TranslationRequest,
        allowBoost: Boolean,
        maxTokensOverride: Int? = null,
    ): TranslationResult {
        requireTranslationKey(config)
        if (request.items.isEmpty()) return TranslationResult(emptyList(), TokenUsage(0, 0))
        val configured = maxTokensOverride ?: configuredMaxTokens(config)
        return try {
            translateOnce(config, request, configured)
        } catch (e: ProviderException) {
            if (e.category != ErrorCategory.TRUNCATED) throw e
            if (request.items.size > 1) {
                val mid = request.items.size / 2
                val leftRequest = request.copy(items = request.items.subList(0, mid))
                val left = translateRecursive(config, leftRequest, allowBoost = true)
                val leftById = left.items.associate { it.id to it.text }
                val rightRequest = request.copy(
                    items = request.items.subList(mid, request.items.size),
                    contextBefore = (request.contextBefore + request.items.subList(0, mid).map { it.text }).takeLast(5),
                    contextTranslations = (request.contextTranslations + request.items.subList(0, mid).map { leftById[it.id].orEmpty() }).takeLast(5),
                )
                val right = translateRecursive(config, rightRequest, allowBoost = true)
                return TranslationResult(
                    items = left.items + right.items,
                    usage = TokenUsage(
                        inputTokens = left.usage.inputTokens + right.usage.inputTokens,
                        outputTokens = left.usage.outputTokens + right.usage.outputTokens,
                    ),
                )
            }
            if (allowBoost && configured < MAX_OUTPUT_TOKENS) {
                val boosted = (configured * 2).coerceAtMost(MAX_OUTPUT_TOKENS)
                return translateRecursive(config, request, allowBoost = false, maxTokensOverride = boosted)
            }
            throw ProviderException(
                ErrorCategory.TRUNCATED,
                "Claude 响应被 max_tokens 截断，已自动缩小批次仍不足：请提高最大输出 tokens（当前 $configured）或编辑该句字幕",
                e.httpCode,
                cause = e,
            )
        }
    }

    private suspend fun translateOnce(
        config: ProviderConfig,
        request: TranslationRequest,
        maxTokens: Int,
    ): TranslationResult {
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
                return callMessages(config, prompt, attempt, maxTokens)
            } catch (e: ProviderException) {
                if (firstError == null) firstError = e
                if (e.category == ErrorCategory.TRUNCATED) throw e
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
        maxTokens: Int,
    ): TranslationResult {
        val body = buildJsonObject {
            put("model", config.model)
            put("max_tokens", maxTokens)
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

    private fun configuredMaxTokens(config: ProviderConfig): Int =
        config.extra[ProviderTemplates.KEY_MAX_TOKENS]?.toIntOrNull()?.coerceIn(256, MAX_OUTPUT_TOKENS)
            ?: DEFAULT_MAX_TOKENS

    companion object {
        const val ANTHROPIC_VERSION = "2026-10-21"
        const val DEFAULT_MAX_TOKENS = 8192
        const val MAX_OUTPUT_TOKENS = 16384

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
                throw ProviderException(ErrorCategory.TRUNCATED, "Claude 响应被 max_tokens 截断，正在自动缩小批次重试")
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
