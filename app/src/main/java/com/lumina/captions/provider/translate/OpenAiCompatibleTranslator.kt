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
import com.lumina.captions.provider.parseOpenAiModelIds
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
 * OpenAI-compatible `/chat/completions` translator.
 * Covers OpenAI, DeepSeek, Qwen (DashScope compatible mode), GLM, MiniMax, OpenRouter,
 * SiliconFlow and arbitrary compatible endpoints.
 *
 * Request options degrade automatically on HTTP 400: JSON mode off, `max_tokens` instead of
 * `max_completion_tokens`, no token cap, no temperature — for gateways with stricter schemas.
 */
class OpenAiCompatibleTranslator(
    private val baseClient: OkHttpClient,
) : TranslationProvider {
    override val adapterId: String = Adapters.OPENAI_CHAT

    private data class ChatOptions(
        val jsonMode: Boolean,
        val tokenParam: String,
        val includeMaxTokens: Boolean,
        val includeTemperature: Boolean,
        val disableThinking: Boolean = false,
    )

    override suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult {
        requireTranslationKey(config)
        if (request.items.isEmpty()) return TranslationResult(emptyList(), TokenUsage(0, 0))
        val prompt = TranslationPrompt.build(request)
        val jsonMode = config.extra[ProviderTemplates.KEY_JSON_MODE]?.toBooleanStrictOrNull() ?: true
        val tokenParam = config.extra[ProviderTemplates.KEY_MAX_TOKENS_PARAM]
            ?.takeIf { it == "max_tokens" || it == "max_completion_tokens" } ?: "max_tokens"
        val explicitDisableThinking = config.extra[ProviderTemplates.KEY_DISABLE_THINKING]?.toBooleanStrictOrNull()
        val disableThinking = explicitDisableThinking ?: (
            config.baseUrl.contains("opencode.ai/inference/go", ignoreCase = true) &&
                config.model.trim().startsWith("deepseek", ignoreCase = true)
            )
        val baseAttempts = listOf(
            ChatOptions(jsonMode, tokenParam, includeMaxTokens = true, includeTemperature = true),
            ChatOptions(false, "max_tokens", includeMaxTokens = true, includeTemperature = true),
            ChatOptions(false, "max_tokens", includeMaxTokens = true, includeTemperature = false),
            ChatOptions(false, "max_tokens", includeMaxTokens = false, includeTemperature = false),
        )
        // Try the requested thinking mode first; if a gateway/model rejects it with HTTP 400,
        // retry once without the thinking field before continuing the regular fallback ladder.
        val attempts = (
            if (disableThinking) {
                listOf(baseAttempts.first().copy(disableThinking = true)) + baseAttempts
            } else {
                baseAttempts
            }
        ).distinct()
        var firstError: ProviderException? = null
        for (option in attempts) {
            try {
                return callChat(config, prompt, option)
            } catch (e: ProviderException) {
                if (firstError == null) firstError = e
                if (e.category != ErrorCategory.BAD_REQUEST) throw e
            }
        }
        throw firstError ?: ProviderException(ErrorCategory.BAD_REQUEST, "翻译请求被服务拒绝")
    }

    private suspend fun callChat(
        config: ProviderConfig,
        prompt: TranslationPrompt.Built,
        option: ChatOptions,
    ): TranslationResult {
        val maxTokens = config.extra[ProviderTemplates.KEY_MAX_TOKENS]?.toIntOrNull()?.coerceIn(256, 8192) ?: 2048
        val body = buildJsonObject {
            put("model", config.model)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", prompt.system)
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt.user)
                })
            }
            if (option.includeTemperature) put("temperature", 0.2)
            put("stream", false)
            if (option.includeMaxTokens) put(option.tokenParam, maxTokens)
            if (option.jsonMode) {
                putJsonObject("response_format") { put("type", "json_object") }
            }
            if (option.disableThinking) {
                // OpenCode Go / DeepSeek-style gateways: disable reasoning tokens for low latency.
                putJsonObject("thinking") { put("type", "disabled") }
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
        return parseChatResponse(responseBody, prompt)
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        requireTranslationKey(config)
        val started = System.currentTimeMillis()
        return try {
            val models = listModels(config)
            ConnectionTestResult(
                ok = true,
                message = "连接成功，可用模型 ${models.size} 个",
                models = models.take(60),
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: ProviderException) {
            val hint = if (e.httpCode == 404) "（该服务未提供 /models 接口，可保存后直接翻译测试）" else ""
            ConnectionTestResult(
                ok = false,
                message = (e.message ?: "连接失败") + hint,
                latencyMs = System.currentTimeMillis() - started,
            )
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
        fun parseChatResponse(body: String, prompt: TranslationPrompt.Built): TranslationResult {
            val root = runCatching { LUMINA_JSON.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "翻译服务返回了非 JSON 内容")
            checkEmbeddedError(root)?.let { throw it }
            val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "翻译响应缺少 choices")
            val finishReason = choice.str("finish_reason")
            val message = choice["message"] as? JsonObject
                ?: throw ProviderException(ErrorCategory.INVALID_RESPONSE, "翻译响应缺少 message")
            val content = extractContent(message)
            if (content.isBlank()) {
                throw ProviderException(
                    ErrorCategory.INVALID_RESPONSE,
                    "翻译模型返回了空内容" + if (!finishReason.isNullOrBlank()) "（finish_reason=$finishReason）" else "",
                )
            }
            if (finishReason == "length") {
                throw ProviderException(ErrorCategory.INVALID_RESPONSE, "翻译输出达到长度上限被截断，请减少批量或增大 maxTokens")
            }
            val expectedIds = expectedCueIds(prompt)
            val items = TranslationParser.parse(content, expectedIds)
            val usage = root["usage"] as? JsonObject
            val input = usage?.int("prompt_tokens") ?: usage?.int("input_tokens")
            val output = usage?.int("completion_tokens") ?: usage?.int("output_tokens")
            val estimated = TokenUsage.estimate(
                prompt.system + prompt.user,
                items.joinToString("\n") { it.text },
            )
            return TranslationResult(
                items = items,
                usage = TokenUsage(
                    inputTokens = input?.takeIf { it > 0 } ?: estimated.inputTokens,
                    outputTokens = output?.takeIf { it > 0 } ?: estimated.outputTokens,
                ),
            )
        }

        private fun extractContent(message: JsonObject): String {
            return when (val content = message["content"]) {
                is JsonPrimitive -> content.contentOrNull.orEmpty()
                is JsonArray -> content.mapNotNull { part ->
                    val obj = part as? JsonObject ?: return@mapNotNull (part as? JsonPrimitive)?.contentOrNull
                    obj.str("text") ?: (obj["text"] as? JsonObject)?.str("value")
                }.joinToString("")
                else -> ""
            }.trim()
        }

        internal fun expectedCueIds(prompt: TranslationPrompt.Built): List<Int> {
            val promptObject = LUMINA_JSON.parseToJsonElement(prompt.user) as? JsonObject ?: return emptyList()
            val cues = promptObject["cues"] as? JsonArray ?: return emptyList()
            return cues.mapNotNull { element ->
                val id = (element as? JsonObject)?.get("id") as? JsonPrimitive
                id?.contentOrNull?.toIntOrNull()
            }
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    }
}

internal fun requireTranslationKey(config: ProviderConfig) {
    if (!config.builtInDemo && config.apiKey.isBlank()) {
        throw ProviderException(ErrorCategory.CONFIG, "尚未配置 ${config.name} 的 API Key")
    }
}
