package com.lumina.captions.realtime

import android.os.SystemClock
import com.lumina.captions.audio.FinalReason
import com.lumina.captions.audio.SpeechChunk
import com.lumina.captions.audio.WavUtils
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.provider.AiGateway
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.translate.TranslationInput
import com.lumina.captions.provider.translate.TranslationRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Realtime caption pipeline:
 *   VAD chunks -> interim ASR (cancellable, superseded by newer chunks)
 *              -> final queue -> ASR -> context-aware translation -> state bus
 *
 * Finals are processed strictly in order; interim results for finalized/stale segments are dropped.
 * Temporary WAV files live in cacheDir/realtime_tmp and are deleted after each request.
 */
class RealtimePipeline(
    private val gateway: AiGateway,
    private val settings: AppSettings,
    private val asrProviderId: Long?,
    private val translationProviderId: Long?,
    private val tempParentDir: File,
    private val audioStartElapsedMs: Long,
    private val onFatalError: (String) -> Unit,
    private val onPipelineWarning: (String?) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val finalChannel = Channel<SpeechChunk>(
        capacity = 48,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val pausedFlow = MutableStateFlow(false)
    private val stopped = AtomicBoolean(false)
    private val latestInterimRequested = AtomicLong(-1L)
    private val latestFinalizedSegment = AtomicLong(-1L)
    private val tempDir = File(tempParentDir, "realtime_tmp").apply { mkdirs() }

    private var interimJob: Job? = null
    private var finalJob: Job? = null

    private val contextLock = Any()
    private val contextSources = ArrayDeque<String>()
    private val contextTranslations = ArrayDeque<String>()
    private var lastInterimTranslatedText: String = ""
    private var lastInterimTranslatedAt: Long = 0L

    fun start() {
        if (stopped.get()) return
        finalJob = scope.launch {
            for (chunk in finalChannel) {
                if (stopped.get()) break
                pausedFlow.filter { !it }.first()
                if (stopped.get()) break
                try {
                    processFinal(chunk)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ProviderException) {
                    if (handleProviderFailure(e)) break
                } catch (e: Exception) {
                    onPipelineWarning("处理字幕片段失败：${e.message?.take(100) ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    /** Called from the capture thread for every chunk emitted by the VAD. */
    fun onChunk(chunk: SpeechChunk) {
        if (stopped.get()) return
        if (chunk.isFinal) {
            latestInterimRequested.set(-1L)
            interimJob?.cancel()
            interimJob = null
            val result = finalChannel.trySend(chunk)
            if (result.isFailure) {
                onPipelineWarning("字幕处理队列异常，已跳过当前片段")
            }
        } else {
            if (pausedFlow.value) return
            latestInterimRequested.set(chunk.segmentId)
            interimJob?.cancel()
            interimJob = scope.launch {
                try {
                    processInterim(chunk)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ProviderException) {
                    if (!handleProviderFailure(e)) {
                        // Interim failures are non-fatal; the final pass will report if needed.
                    }
                } catch (_: Exception) {
                    // Interim failures are best-effort and never break the session.
                }
            }
        }
    }

    fun setPaused(paused: Boolean) {
        pausedFlow.value = paused
        if (paused) {
            latestInterimRequested.set(-1L)
            interimJob?.cancel()
            interimJob = null
        }
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        latestInterimRequested.set(-1L)
        interimJob?.cancel()
        finalJob?.cancel()
        finalChannel.close()
        scope.cancel()
        runCatching { tempDir.deleteRecursively() }
    }

    private suspend fun processInterim(chunk: SpeechChunk) {
        if (isStaleInterim(chunk.segmentId)) return
        val result = transcribe(chunk, tag = "i${chunk.segmentId}")
        if (isStaleInterim(chunk.segmentId)) return
        val source = result.segments.joinToString(" ") { it.text.trim() }.trim()
        if (source.isEmpty()) return
        RealtimeStateBus.publishInterim(
            sequence = chunk.segmentId * 1000L,
            segmentId = chunk.segmentId,
            source = source,
            translation = null,
        )
        val now = SystemClock.elapsedRealtime()
        val shouldTranslate = source != lastInterimTranslatedText && now - lastInterimTranslatedAt >= 900L
        if (!shouldTranslate) return
        if (sameExplicitLanguage()) return
        val translation = try {
            translate(listOf(source)).firstOrNull().orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            handleProviderFailure(e)
            return
        }
        if (isStaleInterim(chunk.segmentId)) return
        lastInterimTranslatedText = source
        lastInterimTranslatedAt = SystemClock.elapsedRealtime()
        if (translation.isNotBlank()) {
            RealtimeStateBus.publishInterim(
                sequence = chunk.segmentId * 1000L,
                segmentId = chunk.segmentId,
                source = source,
                translation = translation,
            )
        }
    }

    private suspend fun processFinal(chunk: SpeechChunk) {
        latestFinalizedSegment.accumulateAndGet(chunk.segmentId, ::maxOf)
        val result = transcribe(chunk, tag = "f${chunk.segmentId}")
        val sources = result.segments.map { it.text.trim() }.filter { it.isNotEmpty() }
        if (sources.isEmpty()) {
            onPipelineWarning(null)
            return
        }
        val latencyBase = SystemClock.elapsedRealtime()
        if (sameExplicitLanguage()) {
            publishFinals(chunk, sources, sources, latencyBase, null)
            rememberContext(sources, sources)
            onPipelineWarning(null)
            return
        }

        // Publish the final source immediately; translation updates the same entries when ready.
        val latencyMs = (latencyBase - (audioStartElapsedMs + chunk.endMs)).coerceAtLeast(0L)
        sources.forEachIndexed { index, source ->
            RealtimeStateBus.publishFinalSource(
                sequence = chunk.segmentId * 1000L + 1L + index,
                source = source,
                latencyMs = latencyMs,
            )
        }

        val translations: List<String> = try {
            translate(sources)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            val translationError = e.message ?: "翻译失败"
            val blanks = List(sources.size) { "" }
            publishTranslations(chunk, blanks.size, blanks, translationError)
            rememberContext(sources, blanks)
            if (isFatal(e)) throw e
            onPipelineWarning("翻译失败（原文已保留）：$translationError")
            return
        }
        publishTranslations(chunk, sources.size, translations, null)
        rememberContext(sources, translations)
        onPipelineWarning(null)
    }

    private fun publishTranslations(
        chunk: SpeechChunk,
        count: Int,
        translations: List<String>,
        translationError: String?,
    ) {
        for (index in 0 until count) {
            val translation = translations.getOrElse(index) { "" }
            RealtimeStateBus.publishFinalTranslation(
                sequence = chunk.segmentId * 1000L + 1L + index,
                translation = translation,
                translationError = translationError?.takeIf { translation.isBlank() },
            )
        }
    }

    private fun publishFinals(
        chunk: SpeechChunk,
        sources: List<String>,
        translations: List<String>,
        latencyBase: Long,
        translationError: String?,
    ) {
        val latencyMs = (latencyBase - (audioStartElapsedMs + chunk.endMs)).coerceAtLeast(0L)
        sources.forEachIndexed { index, source ->
            val translation = translations.getOrElse(index) { "" }
            RealtimeStateBus.publishFinal(
                sequence = chunk.segmentId * 1000L + 1L + index,
                source = source,
                translation = translation,
                latencyMs = latencyMs,
                translationError = translationError?.takeIf { translation.isBlank() },
            )
        }
    }

    private suspend fun transcribe(chunk: SpeechChunk, tag: String): com.lumina.captions.domain.model.AsrResult {
        val file = File(tempDir, "rt_${tag}_${System.nanoTime()}.wav")
        file.parentFile?.mkdirs()
        WavUtils.writePcm16Wav(file, chunk.pcm)
        val durationMs = if (chunk.pcm.isNotEmpty()) {
            chunk.durationMs.coerceAtLeast(1L)
        } else 0L
        val prompt = synchronized(contextLock) {
            contextSources.takeLast(3).joinToString(" ").takeLast(600).ifBlank { null }
        }
        try {
            return gateway.transcribe(
                request = AsrRequest(
                    audioFile = file,
                    languageCode = settings.sourceLanguage,
                    durationMs = durationMs,
                    sequence = chunk.segmentId.toInt(),
                    prompt = prompt,
                ),
                providerId = asrProviderId,
                allowBackup = true,
            )
        } finally {
            runCatching { file.delete() }
        }
    }

    private suspend fun translate(sources: List<String>): List<String> {
        val (ctxSources, ctxTranslations) = synchronized(contextLock) {
            contextSources.takeLast(5) to contextTranslations.takeLast(5)
        }
        val request = TranslationRequest(
            items = sources.mapIndexed { index, text -> TranslationInput(index + 1, text) },
            sourceLanguage = settings.sourceLanguage,
            targetLanguage = settings.targetLanguage,
            contextBefore = ctxSources,
            contextTranslations = ctxTranslations,
            glossary = settings.parseGlossary(),
            customPrompt = settings.customTranslationPrompt,
        )
        val result = gateway.translate(
            request = request,
            providerId = translationProviderId,
            allowBackup = true,
        )
        val byId = result.items.associate { it.id to it.text }
        return sources.indices.map { byId[it + 1].orEmpty() }
    }

    private fun rememberContext(sources: List<String>, translations: List<String>) {
        synchronized(contextLock) {
            sources.forEachIndexed { index, source ->
                contextSources.addLast(source)
                contextTranslations.addLast(translations.getOrElse(index) { "" })
                while (contextSources.size > 5) contextSources.removeFirst()
                while (contextTranslations.size > 5) contextTranslations.removeFirst()
            }
        }
    }

    private fun sameExplicitLanguage(): Boolean =
        settings.sourceLanguage != "auto" && settings.sourceLanguage == settings.targetLanguage

    private fun isStaleInterim(segmentId: Long): Boolean =
        stopped.get() || pausedFlow.value ||
            segmentId <= latestFinalizedSegment.get() ||
            latestInterimRequested.get() != segmentId

    /** Returns true when the failure is fatal for the session. */
    private fun handleProviderFailure(e: ProviderException): Boolean {
        if (!isFatal(e)) {
            onPipelineWarning(e.message ?: "AI 服务暂时不可用")
            return false
        }
        val message = e.message ?: "AI 服务配置或鉴权异常"
        if (stopped.compareAndSet(false, true)) {
            latestInterimRequested.set(-1L)
            interimJob?.cancel()
            finalJob?.cancel()
            finalChannel.close()
            onFatalError(message)
            scope.cancel()
            runCatching { tempDir.deleteRecursively() }
        }
        return true
    }

    private fun isFatal(e: ProviderException): Boolean = e.category in setOf(
        ErrorCategory.AUTH,
        ErrorCategory.PAYMENT,
        ErrorCategory.FORBIDDEN,
        ErrorCategory.QUOTA,
        ErrorCategory.BUDGET,
        ErrorCategory.CONFIG,
    )
}
