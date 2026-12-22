package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.DemoScript
import kotlinx.coroutines.delay

/** Offline demo translator with a fixed phrase book; zero network calls and zero cost. */
class MockTranslationProvider : TranslationProvider {
    override val adapterId: String = Adapters.MOCK_TRANSLATION

    override suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult {
        delay(220)
        val target = Languages.byCode(request.targetLanguage)
        val reverseEnglish = DemoScript.dictionary.entries.associate { (en, zh) -> zh to en }
        val items = request.items.map { item ->
            val source = item.text.trim()
            val translated = when {
                request.targetLanguage == request.sourceLanguage && request.sourceLanguage != "auto" -> source
                request.targetLanguage.startsWith("zh") -> DemoScript.dictionary[source]
                    ?: "（演示译文）$source"
                request.targetLanguage == "en" -> DemoScript.dictionary[source]?.let { reverseEnglish[it] }
                    ?: "Demo translation: $source"
                else -> "【${target.labelZh}演示译文】$source"
            }
            TranslatedItem(item.id, translated)
        }
        return TranslationResult(
            items = items,
            usage = TokenUsage.estimate(
                request.items.joinToString("\n") { it.text },
                items.joinToString("\n") { it.text },
            ),
        )
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult =
        ConnectionTestResult(true, "演示翻译可用：内置短句词库，不调用网络")

    override suspend fun listModels(config: ProviderConfig): List<String> = listOf("lumina-demo-translate")
}
