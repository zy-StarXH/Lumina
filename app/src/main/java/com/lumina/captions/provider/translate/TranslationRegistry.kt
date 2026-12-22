package com.lumina.captions.provider.translate

import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import okhttp3.OkHttpClient

/** Maps persisted adapter IDs to stateless translation implementations. */
class TranslationRegistry(client: OkHttpClient) {
    private val adapters: Map<String, TranslationProvider> = listOf(
        OpenAiCompatibleTranslator(client),
        OpenCodeGoTranslator(client),
        GeminiTranslator(client),
        AnthropicTranslator(client),
        MockTranslationProvider(),
    ).associateBy { it.adapterId }

    fun get(adapterId: String): TranslationProvider = adapters[adapterId]
        ?: throw ProviderException(ErrorCategory.CONFIG, "不支持的翻译适配器：$adapterId")

    fun adapterIds(): List<String> = adapters.keys.toList()
}
