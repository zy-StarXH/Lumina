package com.lumina.captions.provider.asr

import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import okhttp3.OkHttpClient

/** Maps persisted adapter IDs to stateless ASR implementations. */
class AsrRegistry(client: OkHttpClient) {
    private val adapters: Map<String, AsrProvider> = listOf(
        OpenAiCompatibleAsrProvider(client),
        DeepSeekAsrProvider(client),
        DeepgramAsrProvider(client),
        AzureFastAsrProvider(client),
        GoogleV1AsrProvider(client),
        AliyunQwenAsrProvider(client),
        MockAsrProvider(),
    ).associateBy { it.adapterId }

    fun get(adapterId: String): AsrProvider = adapters[adapterId]
        ?: throw ProviderException(ErrorCategory.CONFIG, "不支持的语音识别适配器：$adapterId")

    fun adapterIds(): List<String> = adapters.keys.toList()
}
