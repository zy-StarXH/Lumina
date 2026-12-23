package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
import okhttp3.OkHttpClient

/**
 * Native OpenCode Go gateway adapter.
 *
 * OpenCode Go exposes an OpenAI-compatible inference endpoint at
 * `https://opencode.ai/inference/go/openai/v1` (`/chat/completions`, `/models`) and accepts the
 * user's `oc_sk_...` key as a Bearer token. OpenCode recommends a descriptive User-Agent and a
 * stable session header so requests are attributed consistently and prompt caching can work.
 * Translation, model listing and connection checks are delegated to the OpenAI-compatible codec.
 */
class OpenCodeGoTranslator(
    baseClient: OkHttpClient,
) : TranslationProvider {
    override val adapterId: String = Adapters.OPENCODE_GO_CHAT

    private val delegate = OpenAiCompatibleTranslator(baseClient)

    override suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult =
        delegate.translate(normalize(config), request)

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult =
        delegate.testConnection(normalize(config))

    override suspend fun listModels(config: ProviderConfig): List<String> =
        delegate.listModels(normalize(config))

    private fun normalize(config: ProviderConfig): ProviderConfig {
        val defaults = linkedMapOf(
            "User-Agent" to USER_AGENT,
            "x-opencode-session" to SESSION_HEADER,
        )
        defaults.putAll(config.customHeaders)
        val extras = config.extra.toMutableMap()
        if (!extras.containsKey(ProviderTemplates.KEY_JSON_MODE)) {
            extras[ProviderTemplates.KEY_JSON_MODE] = "true"
        }
        if (!extras.containsKey(ProviderTemplates.KEY_DISABLE_THINKING)) {
            // OpenCode Go's DeepSeek endpoints default to thinking enabled (reasoning tokens
            // 143–242 on an 8-cue batch, 4.8–10.2 s). Disabling it keeps translations ~1.5–4 s
            // with identical quality; other models (e.g. Claude) do not accept the field.
            extras[ProviderTemplates.KEY_DISABLE_THINKING] = isDeepSeekModel(config.model).toString()
        }
        return config.copy(
            baseUrl = normalizeBaseUrl(config.baseUrl),
            customHeaders = defaults,
            extra = extras,
        )
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://opencode.ai/inference/go/openai/v1"
        const val USER_AGENT = "Lumina-Captions/1.3"
        const val SESSION_HEADER = "lumina-captions-translation"

        fun isDeepSeekModel(model: String): Boolean =
            model.trim().lowercase().startsWith("deepseek")

        /** Accepts the OpenAI-compatible base, or the shorter Go gateway roots from the docs. */
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return DEFAULT_BASE_URL
            return when {
                trimmed.endsWith("/openai/v1") -> trimmed
                trimmed.endsWith("/inference/go/openai") -> "$trimmed/v1"
                trimmed.endsWith("/inference/go") -> "$trimmed/openai/v1"
                else -> trimmed
            }
        }
    }
}
