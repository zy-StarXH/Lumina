package com.lumina.captions.provider.asr

import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import java.io.File

data class AsrRequest(
    val audioFile: File,
    val languageCode: String,
    val durationMs: Long,
    /** Monotonic chunk index; used by the offline demo provider only. */
    val sequence: Int = 0,
    val prompt: String? = null,
)

interface AsrProvider {
    val adapterId: String

    suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult

    suspend fun testConnection(config: ProviderConfig): ConnectionTestResult

    /** Returns model IDs when the upstream exposes a model listing endpoint. */
    suspend fun listModels(config: ProviderConfig): List<String> = emptyList()
}

internal fun requireApiKey(config: ProviderConfig) {
    if (!config.builtInDemo && config.apiKey.isBlank()) {
        throw com.lumina.captions.provider.ProviderException(
            com.lumina.captions.provider.ErrorCategory.CONFIG,
            "尚未配置 ${config.name} 的 API Key",
        )
    }
}
