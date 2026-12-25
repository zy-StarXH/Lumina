package com.lumina.captions.realtime

import android.os.SystemClock
import com.lumina.captions.audio.SpeechChunk
import com.lumina.captions.audio.WavUtils
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.provider.AiGateway
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.translate.TranslationInput
import com.lumina.captions.provider.translate.TranslationRequest
import com.lumina.captions.provider.translate.TranslationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Realtime caption pipeline (v1.4.0 parallel + pre-translated):
 *
 *   VAD interim chunk -> cancellable interim ASR -> immediate interim source
 *                                     \-> background pre-translation cached by normalized text
 *   VAD final chunk   -> parallel ASR (HTTP concurrency 2, local sherpa 1) -> publish final source
 *                     -> cache hit: publish translation instantly
 *                     -> cache miss: parallel MT (concurrency 2, decoupled from ASR) -> patch in place
 *
 * - `sessionEpoch` invalidates every in-flight result on pause/stop/auto-pause; HTTP OkHttp calls
 *   are cancelled via coroutine cancellation and non-interruptible local native decode results are
 *   discarded instead of published.
 * - Context window is committed in segmentId order even when translations finish out of order.
 */
class RealtimePipeline(
    private val gateway: AiGateway? = null,
    private val settings: AppSettings,
    private val asrProviderId: Long?,
    private val translationProviderId: Long?,
    private val tempParentDir: File,
    private val audioStartElapsedMs: Long,
    private val onFatalError: (String) -> Unit,
    private val onPipelineWarning: (String?) -> Unit,
    private val isLocalAsr: Boolean = false,
    parentScope: CoroutineScope? = null,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val transcribeFn: suspend (AsrRequest, Long?, Boolean) -> AsrResult = { req, id, backup ->
        requireNotNull(gateway) { "gateway or transcribeFn must be provided" }.transcribe(req, id, backup)
    },
    private val translateFn: suspend (TranslationRequest, Long?, Boolean) -> TranslationResult = { req, id, backup ->
        requireNotNull(gateway) { "gateway or translateFn must be provided" }.translate(req, id, backup)
    },
) {
    private val scope: CoroutineScope = parentScope?.let {
        CoroutineScope(it.coroutineContext + SupervisorJob(it.coroutineContext[Job]))
    } ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val finalChannel = Channel<SpeechChunk>(capacity = 48)
    private val pausedFlow = MutableStateFlow(false)
    private val stopped = AtomicBoolean(false)
    private val sessionEpoch = AtomicLong(0L)
    private val latestInterimRequested = AtomicLong(-1L)
    private val latestFinalizedSegment = AtomicLong(-1L)
    private val tempDir = File(tempParentDir, "realtime_tmp").apply { mkdirs() }

    private val asrPermits = Semaphore(if (isLocalAsr) 1 else 2)
    private val mtPermits = Semaphore(2)
    private val trackedJobs = ConcurrentHashMap.newKeySet<Job>()

    private val reorderLock = Any()
    private val contextLock = Any()
    private val contextSources = ArrayDeque<String>()
    private val contextTranslations = ArrayDeque<String>()
    private val contextOrderBuffer = TreeMap<Long, Pair<List<String>, List<String>>>()
    private val inFlightSegmentIds = ConcurrentHashMap.newKeySet<Long>()

    private val preCacheLock = Any()
    private val preTransCache = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > 32
    }
    private val preTranslateInFlight = ConcurrentHashMap.newKeySet<String>()
    private val lastPreTranslateAtBySegment = ConcurrentHashMap<Long, Long>()

    private var interimJob: Job? = null
    private var finalJob: Job? = null

    fun start() {
        if (stopped.get()) return
        finalJob = scope.launch {
            for (chunk in finalChannel) {
                if (stopped.get()) break
                pausedFlow.filter { !it }.first()
                if (stopped.get()) break
                launchFinal(chunk)
            }
        }
    }

    /** Called from the capture thread for every chunk emitted by the VAD. */
    fun onChunk(chunk: SpeechChunk) {
        if (stopped.get() || pausedFlow.value) return
        val epoch = sessionEpoch.get()
        if (chunk.isFinal) {
            latestInterimRequested.set(-1L)
            interimJob?.cancel()
            interimJob = null
            if (finalChannel.trySend(chunk).isFailure) {
                onPipelineWarning("字幕处理队列异常，已跳过当前片段")
            }
        } else {
            latestInterimRequested.set(chunk.segmentId)
            interimJob?.cancel()
            interimJob = launchTracked {
                try {
                    processInterim(chunk, epoch)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ProviderException) {
                    if (epoch == sessionEpoch.get()) handleProviderFailure(e)
                } catch (_: Exception) {
                    // Interim failures are best-effort and never break the session.
                }
            }
        }
    }

    private fun launchFinal(chunk: SpeechChunk) {
        val epoch = sessionEpoch.get()
        val segmentId = chunk.segmentId
        latestFinalizedSegment.accumulateAndGet(segmentId, ::maxOf)
        inFlightSegmentIds.add(segmentId)
        launchTracked {
            try {
                processFinal(chunk, epoch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ProviderException) {
                if (epoch == sessionEpoch.get()) handleProviderFailure(e)
            } catch (e: Exception) {
                if (epoch == sessionEpoch.get()) {
                    onPipelineWarning("处理字幕片段失败：${e.message?.take(100) ?: e.javaClass.simpleName}")
                }
            } finally {
                inFlightSegmentIds.remove(segmentId)
                flushContextOrder()
            }
        }
    }

    fun setPaused(paused: Boolean) {
        setPaused(paused, clearQueue = true)
    }

    /** Pauses (or resumes) processing. Pausing cancels in-flight ASR/MT and drops queued work. */
    fun setPaused(paused: Boolean, clearQueue: Boolean) {
        val wasPaused = pausedFlow.value
        pausedFlow.value = paused
        if (paused) {
            sessionEpoch.incrementAndGet()
            latestInterimRequested.set(-1L)
            interimJob?.cancel()
            interimJob = null
            cancelTrackedJobs()
            inFlightSegmentIds.clear()
            synchronized(reorderLock) { contextOrderBuffer.clear() }
            if (clearQueue) {
                while (finalChannel.tryReceive().isSuccess) Unit
            }
            synchronized(preCacheLock) { preTransCache.clear() }
            preTranslateInFlight.clear()
            lastPreTranslateAtBySegment.clear()
        } else if (wasPaused) {
            sessionEpoch.incrementAndGet()
        }
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        sessionEpoch.incrementAndGet()
        latestInterimRequested.set(-1L)
        cancelTrackedJobs()
        finalJob?.cancel()
        finalChannel.close()
        scope.cancel()
        runCatching { tempDir.deleteRecursively() }
    }

    private fun cancelTrackedJobs() {
        trackedJobs.forEach { it.cancel() }
        trackedJobs.clear()
    }

    private fun launchTracked(
        start: CoroutineStart = CoroutineStart.DEFAULT,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        val job = scope.launch(start = start) { block() }
        trackedJobs.add(job)
        job.invokeOnCompletion { trackedJobs.remove(job) }
        return job
    }

    private fun isEpochCurrent(epoch: Long): Boolean =
        !stopped.get() && !pausedFlow.value && epoch == sessionEpoch.get()

    private suspend fun processInterim(chunk: SpeechChunk, epoch: Long) {
        if (!isEpochCurrent(epoch) || isStaleInterim(chunk.segmentId)) return
        val result = transcribe(chunk, tag = "i${chunk.segmentId}")
        if (!isEpochCurrent(epoch) || isStaleInterim(chunk.segmentId)) return
        val source = result.segments.joinToString(" ") { it.text.trim() }.trim()
        if (source.isEmpty()) return
        RealtimeStateBus.publishInterim(
            sequence = chunk.segmentId * 1000L,
            segmentId = chunk.segmentId,
            source = source,
            translation = null,
        )
        if (sameExplicitLanguage()) return

        // Pre-translate partial text in an independent tracked job: a newer interim ASR request
        // does not cancel it, and if the final text matches we skip the final MT call entirely.
        val normalized = normalizeForCache(source)
        val lastAt = lastPreTranslateAtBySegment[chunk.segmentId] ?: 0L
        if (preTransCacheGet(normalized) == null &&
            preTranslateInFlight.add(normalized) &&
            (lastAt == 0L || clock() - lastAt >= 600L)
        ) {
            lastPreTranslateAtBySegment[chunk.segmentId] = clock()
            launchTracked {
                try {
                    mtPermits.withPermit {
                        val tr = translate(listOf(source)).firstOrNull().orEmpty()
                        if (tr.isNotBlank()) {
                            preTransCachePut(normalized, tr)
                            if (isEpochCurrent(epoch) && !isStaleInterim(chunk.segmentId)) {
                                RealtimeStateBus.publishInterim(
                                    sequence = chunk.segmentId * 1000L,
                                    segmentId = chunk.segmentId,
                                    source = source,
                                    translation = tr,
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ProviderException) {
                    if (epoch == sessionEpoch.get()) handleProviderFailure(e)
                } catch (_: Exception) {
                    // Ignore pre-translation failures; final MT will retry.
                } finally {
                    preTranslateInFlight.remove(normalized)
                }
            }
        }
    }

    private suspend fun processFinal(chunk: SpeechChunk, epoch: Long) {
        val anchorMs = if (chunk.capturedEndElapsedMs > 0L) chunk.capturedEndElapsedMs
            else audioStartElapsedMs + chunk.endMs
        val sources: List<String> = try {
            asrPermits.withPermit {
                val result = transcribe(chunk, tag = "f${chunk.segmentId}")
                result.segments.map { it.text.trim() }.filter { it.isNotEmpty() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            if (epoch == sessionEpoch.get()) handleProviderFailure(e)
            return
        }

        if (!isEpochCurrent(epoch)) return
        latestFinalizedSegment.accumulateAndGet(chunk.segmentId, ::maxOf)
        if (sources.isEmpty()) {
            onPipelineWarning(null)
            return
        }

        val latencyMs = (clock() - anchorMs).coerceAtLeast(0L)
        val sequences = sources.mapIndexed { index, _ -> chunk.segmentId * 1000L + 1L + index }
        sequences.zip(sources).forEach { (seq, source) ->
            RealtimeStateBus.publishFinalSource(sequence = seq, source = source, latencyMs = latencyMs)
        }

        if (sameExplicitLanguage()) {
            publishTranslations(chunk, sources.size, sources, null, anchorMs)
            commitContextOrdered(chunk.segmentId, sources, sources)
            onPipelineWarning(null)
            return
        }

        // Reuse exact/normalized interim pre-translations so unchanged segments skip final MT.
        val cached = sources.map { preTransCacheGet(normalizeForCache(it)) }
        val translations: List<String>
        if (cached.all { !it.isNullOrBlank() }) {
            translations = cached.map { it.orEmpty() }
        } else {
            try {
                translations = mtPermits.withPermit { translate(sources) }
                sources.zip(translations).forEach { (src, dst) ->
                    if (dst.isNotBlank()) preTransCachePut(normalizeForCache(src), dst)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ProviderException) {
                if (!isEpochCurrent(epoch)) return
                val msg = e.message ?: "翻译失败"
                val blanks = List(sources.size) { "" }
                publishTranslations(chunk, sources.size, blanks, msg, anchorMs)
                commitContextOrdered(chunk.segmentId, sources, blanks)
                if (isFatal(e)) handleProviderFailure(e)
                else onPipelineWarning("翻译失败（原文已保留）：$msg")
                return
            } catch (e: Exception) {
                if (!isEpochCurrent(epoch)) return
                val msg = e.message ?: "翻译失败"
                val blanks = List(sources.size) { "" }
                publishTranslations(chunk, sources.size, blanks, msg, anchorMs)
                commitContextOrdered(chunk.segmentId, sources, blanks)
                onPipelineWarning("翻译失败（原文已保留）：$msg")
                return
            }
        }

        if (!isEpochCurrent(epoch)) return
        publishTranslations(chunk, sources.size, translations, null, anchorMs)
        commitContextOrdered(chunk.segmentId, sources, translations)
        onPipelineWarning(null)
    }

    private fun publishTranslations(
        chunk: SpeechChunk,
        count: Int,
        translations: List<String>,
        translationError: String?,
        anchorMs: Long,
    ) {
        val trLatencyMs = (clock() - anchorMs).coerceAtLeast(0L)
        for (index in 0 until count) {
            val translation = translations.getOrElse(index) { "" }
            RealtimeStateBus.publishFinalTranslation(
                sequence = chunk.segmentId * 1000L + 1L + index,
                translation = translation,
                translationError = translationError?.takeIf { translation.isBlank() },
                translationLatencyMs = trLatencyMs,
            )
        }
    }

    /** Commits context in ascending segmentId order without blocking parallel translation. */
    private fun commitContextOrdered(segmentId: Long, sources: List<String>, translations: List<String>) {
        synchronized(reorderLock) {
            contextOrderBuffer[segmentId] = sources to translations
            flushContextOrderLocked()
        }
    }

    private fun flushContextOrder() {
        synchronized(reorderLock) { flushContextOrderLocked() }
    }

    private fun flushContextOrderLocked() {
        val iterator = contextOrderBuffer.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (inFlightSegmentIds.any { it < entry.key }) break
            val (sources, translations) = entry.value
            rememberContext(sources, translations)
            iterator.remove()
        }
    }

    private fun preTransCacheGet(key: String): String? =
        synchronized(preCacheLock) { preTransCache[key] }

    private fun preTransCachePut(key: String, value: String) {
        if (key.isBlank() || value.isBlank()) return
        synchronized(preCacheLock) { preTransCache[key] = value }
    }

    private fun normalizeForCache(text: String): String = text
        .lowercase()
        .replace(Regex("[\\p{Punct}，。！？、；：“”‘’（）【】…—～]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private suspend fun transcribe(chunk: SpeechChunk, tag: String): AsrResult {
        val file = File(tempDir, "rt_${tag}_${System.nanoTime()}.wav")
        file.parentFile?.mkdirs()
        WavUtils.writePcm16Wav(file, chunk.pcm)
        val durationMs = if (chunk.pcm.isNotEmpty()) chunk.durationMs.coerceAtLeast(1L) else 0L
        val prompt = synchronized(contextLock) {
            contextSources.takeLast(3).joinToString(" ").takeLast(600).ifBlank { null }
        }
        return try {
            transcribeFn(
                AsrRequest(
                    audioFile = file,
                    languageCode = settings.sourceLanguage,
                    durationMs = durationMs,
                    sequence = chunk.segmentId.toInt(),
                    prompt = prompt,
                ),
                asrProviderId,
                true,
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
        val result = translateFn(request, translationProviderId, true)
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

    private fun handleProviderFailure(e: ProviderException): Boolean {
        if (!isFatal(e)) {
            onPipelineWarning(e.message ?: "AI 服务暂时不可用")
            return false
        }
        val message = e.message ?: "AI 服务配置或鉴权异常"
        if (stopped.compareAndSet(false, true)) {
            sessionEpoch.incrementAndGet()
            latestInterimRequested.set(-1L)
            cancelTrackedJobs()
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
