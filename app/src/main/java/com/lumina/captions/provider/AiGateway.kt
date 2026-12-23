package com.lumina.captions.provider

import com.lumina.captions.data.prefs.SettingsRepository
import com.lumina.captions.data.repo.ProviderRepository
import com.lumina.captions.data.repo.UsageRepository
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.asr.AsrRegistry
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.translate.TranslationRegistry
import com.lumina.captions.provider.translate.TranslationRequest
import com.lumina.captions.provider.translate.TranslationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Single entry point for every AI call. Adds:
 *  - active-provider resolution and API-key checks
 *  - monthly spending cap enforcement
 *  - retry/backoff for retryable failures (429/5xx/network/timeout/malformed output)
 *  - automatic fallback to the configured backup provider
 *  - usage and estimated cost accounting
 */
class AiGateway(
    private val providerRepository: ProviderRepository,
    private val usageRepository: UsageRepository,
    private val settingsRepository: SettingsRepository,
    private val asrRegistry: AsrRegistry,
    private val translationRegistry: TranslationRegistry,
) {
    suspend fun transcribe(
        request: AsrRequest,
        providerId: Long? = null,
        allowBackup: Boolean = true,
    ): AsrResult {
        val primary = resolveProvider(AiKind.ASR, providerId)
        checkSpendingCap(primary)
        return executeWithFallback(
            primary = primary,
            kind = AiKind.ASR,
            allowBackup = allowBackup,
            call = { config -> asrRegistry.get(config.adapter).transcribe(config, request) },
            recordUsage = { used, _ ->
                val seconds = request.durationMs.coerceAtLeast(0L) / 1000.0
                val cost = if (used.builtInDemo || used.isLocal) 0.0 else seconds / 60.0 * used.audioCostPerMinute
                usageRepository.record(
                    kind = AiKind.ASR,
                    providerName = used.name,
                    model = used.model,
                    units = seconds,
                    unitLabel = "秒",
                    costUsd = cost,
                    note = "音频 ${request.durationMs} ms",
                )
            },
        )
    }

    suspend fun translate(
        request: TranslationRequest,
        providerId: Long? = null,
        allowBackup: Boolean = true,
    ): TranslationResult {
        val primary = resolveProvider(AiKind.TRANSLATION, providerId)
        checkSpendingCap(primary)
        return executeWithFallback(
            primary = primary,
            kind = AiKind.TRANSLATION,
            allowBackup = allowBackup,
            call = { config -> translationRegistry.get(config.adapter).translate(config, request) },
            recordUsage = { used, result ->
                val input = result.usage.inputTokens.toDouble()
                val output = result.usage.outputTokens.toDouble()
                val cost = if (used.builtInDemo) 0.0 else
                    input / 1_000_000.0 * used.inputCostPerMillion +
                        output / 1_000_000.0 * used.outputCostPerMillion
                usageRepository.record(
                    kind = AiKind.TRANSLATION,
                    providerName = used.name,
                    model = used.model,
                    units = input + output,
                    unitLabel = "tokens",
                    costUsd = cost,
                    note = "翻译 ${request.items.size} 条字幕",
                )
            },
        )
    }

    /** Tests an unsaved or saved config without spending cap checks or usage accounting. */
    suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        return try {
            val adapter = if (config.kind == AiKind.ASR) {
                val provider = asrRegistry.get(config.adapter)
                provider.testConnection(config)
            } else {
                translationRegistry.get(config.adapter).testConnection(config)
            }
            adapter
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            ConnectionTestResult(false, e.message ?: "连接失败")
        } catch (e: Exception) {
            ConnectionTestResult(false, "连接测试失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}")
        }
    }

    suspend fun listModels(config: ProviderConfig): Result<List<String>> = try {
        val models = if (config.kind == AiKind.ASR) {
            asrRegistry.get(config.adapter).listModels(config)
        } else {
            translationRegistry.get(config.adapter).listModels(config)
        }
        Result.success(models)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ProviderException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ProviderException(ErrorCategory.UNKNOWN, redactSecrets(e.message ?: "获取模型列表失败")))
    }

    private suspend fun resolveProvider(kind: AiKind, providerId: Long?): ProviderConfig {
        val config = if (providerId != null) {
            providerRepository.getById(providerId)?.takeIf { it.kind == kind }
                ?: throw ProviderException(ErrorCategory.CONFIG, "所选${kind.labelZh}服务不存在，请重新选择或重新创建任务")
        } else {
            providerRepository.getActive(kind)
                ?: throw ProviderException(ErrorCategory.CONFIG, "尚未启用${kind.labelZh}服务，请前往「AI 服务」配置")
        }
        if (config.requiresApiKey && config.apiKey.isBlank()) {
            throw ProviderException(ErrorCategory.CONFIG, "服务「${config.name}」缺少 API Key，请前往「AI 服务」填写")
        }
        if (!config.builtInDemo && !config.isLocal && !config.baseUrl.startsWith("https://")) {
            throw ProviderException(ErrorCategory.CONFIG, "服务「${config.name}」的 Base URL 必须使用 HTTPS")
        }
        return config
    }

    private suspend fun checkSpendingCap(primary: ProviderConfig) {
        if (primary.builtInDemo || primary.isLocal) return
        val settings = settingsRepository.settings.value
        if (!settings.spendLimitEnabled) return
        val spent = usageRepository.monthCostUsd()
        val cap = settings.spendLimitUsd.coerceAtLeast(0.0)
        if (spent >= cap) {
            throw ProviderException(
                ErrorCategory.BUDGET,
                "本月估算费用 $${"%.4f".format(spent)} 已达到上限 $${"%.2f".format(cap)}，请在设置中调整上限或关闭限额",
            )
        }
    }

    private suspend fun <T> executeWithFallback(
        primary: ProviderConfig,
        kind: AiKind,
        allowBackup: Boolean,
        call: suspend (ProviderConfig) -> T,
        recordUsage: suspend (ProviderConfig, T) -> Unit,
    ): T {
        val backup = if (allowBackup && primary.backupProviderId != null) {
            providerRepository.getById(primary.backupProviderId)?.takeIf {
                it.kind == kind && it.id != primary.id &&
                    (it.builtInDemo || it.isLocal || it.apiKey.isNotBlank()) &&
                    (it.builtInDemo || it.isLocal || it.baseUrl.startsWith("https://"))
            }
        } else {
            null
        }
        val primaryError: ProviderException
        try {
            val value = withRetry(primary, call)
            recordUsage(primary, value)
            return value
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            if (e.category == ErrorCategory.CANCELLED || e.category == ErrorCategory.BUDGET) throw e
            primaryError = e
        }
        if (backup == null) throw primaryError
        return try {
            val value = withRetry(backup, call)
            recordUsage(backup, value)
            value
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            throw ProviderException(
                category = e.category,
                message = "主服务失败（${primaryError.message}）；备用服务「${backup.name}」也失败（${e.message}）",
                httpCode = e.httpCode,
                retryAfterSeconds = e.retryAfterSeconds,
                cause = e,
            )
        }
    }

    private suspend fun <T> withRetry(config: ProviderConfig, call: suspend (ProviderConfig) -> T): T {
        var attempt = 0
        val maxRetries = config.maxRetries.coerceIn(0, 5)
        while (true) {
            try {
                return call(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ProviderException) {
                if (!e.retryable || attempt >= maxRetries) throw e
                val backoff = when {
                    e.retryAfterSeconds != null -> e.retryAfterSeconds * 1000L
                    else -> 800L * (1L shl attempt)
                }
                val waitMs = (backoff + Random.nextLong(0, 250)).coerceIn(200L, 12_000L)
                delay(waitMs)
                attempt++
            }
        }
    }
}
