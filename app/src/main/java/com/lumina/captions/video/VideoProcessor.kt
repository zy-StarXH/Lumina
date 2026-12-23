package com.lumina.captions.video

import android.content.Context
import android.net.Uri
import com.lumina.captions.audio.AudioChunkFile
import com.lumina.captions.audio.AudioChunkInspector
import com.lumina.captions.audio.AudioExtractionException
import com.lumina.captions.audio.AudioExtractor
import com.lumina.captions.audio.ExtractionResult
import com.lumina.captions.data.prefs.SettingsRepository
import com.lumina.captions.data.repo.ProviderRepository
import com.lumina.captions.data.repo.TaskRepository
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.CueStatus
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.SubtitleCue
import com.lumina.captions.domain.model.TaskStage
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.provider.AiGateway
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.redactSecrets
import com.lumina.captions.provider.translate.TranslationInput
import com.lumina.captions.provider.translate.TranslationRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Resumable video subtitle pipeline:
 *   extract 16 kHz WAV chunks -> parallel ASR (bounded by provider maxConcurrency)
 *   -> ordered context-aware translation -> finalize.
 *
 * Checkpoints: each finished ASR chunk's cues are committed and its index recorded before the
 * chunk counts as done; translation commits cue-by-cue per batch. Retrying or relaunching after
 * pause/process death skips completed chunks and already-translated cues.
 */
class VideoProcessor(
    private val context: Context,
    private val taskRepository: TaskRepository,
    private val providerRepository: ProviderRepository,
    private val settingsRepository: SettingsRepository,
    private val gateway: AiGateway,
) {
    suspend fun process(taskId: Long, onProgress: suspend (VideoTask) -> Unit): Boolean {
        var task = taskRepository.getTask(taskId) ?: return false
        if (task.status == TaskStatus.COMPLETED) return true
        val settings = settingsRepository.settings.value
        try {
            val asrId = resolveProviderId(task.asrProviderId, AiKind.ASR)
            val translationId = resolveProviderId(task.translationProviderId, AiKind.TRANSLATION)
            task = task.copy(
                status = TaskStatus.RUNNING,
                errorMessage = null,
                asrProviderId = asrId,
                translationProviderId = translationId,
            )
            taskRepository.saveTask(task)
            onProgress(task)

            val audioDir = taskRepository.taskAudioDir(taskId)
            var existingChunks = AudioChunkInspector.inspect(audioDir)
            val cueCount = taskRepository.cueCount(taskId)
            val allTranscribed = task.chunkCount > 0 &&
                task.completedChunks.size >= task.chunkCount &&
                cueCount > 0

            if (!allTranscribed) {
                val reusable = existingChunks.isNotEmpty() &&
                    task.chunkCount == existingChunks.size &&
                    existingChunks.size == task.chunkCount &&
                    task.completedChunks.all { it in existingChunks.indices }

                if (!reusable) {
                    // Clean restart of extraction and ASR checkpoints (translation hasn't started).
                    runCatching { audioDir.deleteRecursively() }
                    taskRepository.deleteAllCues(taskId)
                    task = (taskRepository.getTask(taskId) ?: task).copy(
                        chunkCount = 0,
                        completedChunks = emptySet(),
                        stage = TaskStage.EXTRACTING,
                        progress = 0.02f,
                    )
                    taskRepository.saveTask(task)
                    onProgress(task)

                    val result = extractAudio(task, Uri.parse(task.uri), audioDir, settings.videoSegmentSeconds, onProgress)
                    existingChunks = result.chunks
                    task = (taskRepository.getTask(taskId) ?: task).copy(
                        chunkCount = existingChunks.size,
                        completedChunks = emptySet(),
                        durationMs = if (task.durationMs > 0) task.durationMs else result.totalDurationMs,
                        stage = TaskStage.TRANSCRIBING,
                        progress = 0.14f,
                    )
                    taskRepository.saveTask(task)
                    onProgress(task)
                }

                val pending = existingChunks.filter { it.index !in task.completedChunks }
                if (pending.isNotEmpty()) {
                    task = task.copy(stage = TaskStage.TRANSCRIBING)
                    taskRepository.saveTask(task)
                    val asrConfig = providerRepository.getById(asrId)
                    val concurrency = (asrConfig?.maxConcurrency ?: 2).coerceIn(1, 8)
                    task = transcribeChunks(task, existingChunks, pending, concurrency, onProgress)
                } else if (task.stage != TaskStage.TRANSLATING) {
                    task = task.copy(stage = TaskStage.TRANSLATING, progress = maxOf(task.progress, 0.58f))
                    taskRepository.saveTask(task)
                    onProgress(task)
                }
            }

            task = translatePending(task, settings, onProgress)

            task = (taskRepository.getTask(taskId) ?: task).copy(
                stage = TaskStage.FINALIZING,
                progress = maxOf(task.progress, 0.96f),
            )
            taskRepository.saveTask(task)
            onProgress(task)

            // Generated audio is temporary; subtitles live in Room. Free disk on completion.
            runCatching { audioDir.deleteRecursively() }

            task = (taskRepository.getTask(taskId) ?: task).copy(
                status = TaskStatus.COMPLETED,
                stage = TaskStage.DONE,
                progress = 1f,
                errorMessage = null,
            )
            taskRepository.saveTask(task)
            onProgress(task)
            return true
        } catch (e: CancellationException) {
            // Paused or cancelled by the user: keep checkpoints, let the caller/UI own the status.
            throw e
        } catch (e: Exception) {
            val current = taskRepository.getTask(taskId) ?: task
            if (current.status != TaskStatus.PAUSED && current.status != TaskStatus.CANCELLED) {
                taskRepository.saveTask(
                    current.copy(
                        status = TaskStatus.FAILED,
                        errorMessage = friendlyMessage(e),
                    )
                )
            }
            return false
        }
    }

    private suspend fun extractAudio(
        task: VideoTask,
        uri: Uri,
        audioDir: java.io.File,
        segmentSeconds: Int,
        onProgress: suspend (VideoTask) -> Unit,
    ): ExtractionResult = coroutineScope {
        val fraction = MutableStateFlow(0f)
        val reporter = launch {
            fraction.collect { f ->
                val p = 0.02f + 0.12f * f.coerceIn(0f, 1f)
                val current = taskRepository.getTask(task.id) ?: return@collect
                val updated = current.copy(stage = TaskStage.EXTRACTING, progress = p)
                taskRepository.saveTask(updated)
                onProgress(updated)
                delay(250)
            }
        }
        try {
            withContext(Dispatchers.IO) {
                AudioExtractor(context).extract(uri, audioDir, segmentSeconds) { f ->
                    fraction.value = f
                }
            }
        } finally {
            reporter.cancel()
        }
    }

    private suspend fun transcribeChunks(
        task: VideoTask,
        allChunks: List<AudioChunkFile>,
        pending: List<AudioChunkFile>,
        concurrency: Int,
        onProgress: suspend (VideoTask) -> Unit,
    ): VideoTask {
        val completed = ConcurrentHashMap.newKeySet<Int>().apply { addAll(task.completedChunks) }
        val lock = Mutex()
        val semaphore = Semaphore(concurrency)
        var snapshot = task
        val totalChunks = allChunks.size.coerceAtLeast(1)

        coroutineScope {
            pending.forEach { chunk ->
                launch(Dispatchers.IO) {
                    semaphore.withPermit {
                        coroutineContext.ensureActive()
                        if (chunk.index in completed) return@withPermit
                        val result = gateway.transcribe(
                            request = AsrRequest(
                                audioFile = chunk.file,
                                languageCode = task.sourceLanguage,
                                durationMs = chunk.durationMs.coerceAtLeast(1L),
                                sequence = chunk.index,
                                prompt = null,
                            ),
                            providerId = task.asrProviderId,
                            allowBackup = true,
                        )
                        val cues = result.segments.mapIndexedNotNull { i, seg ->
                            val text = seg.text.trim()
                            if (text.isEmpty()) return@mapIndexedNotNull null
                            val start = (chunk.startOffsetMs + seg.startMs.coerceAtLeast(0L))
                                .coerceAtLeast(0L)
                            val end = (chunk.startOffsetMs + seg.endMs.coerceAtLeast(seg.startMs + 120L))
                                .coerceAtLeast(start + 120L)
                            SubtitleCue(
                                taskId = task.id,
                                index = chunk.index * TaskRepository.CHUNK_INDEX_STRIDE + i,
                                startMs = start,
                                endMs = end,
                                text = text,
                                translation = "",
                                status = CueStatus.TRANSCRIBED,
                            )
                        }
                        // The user may have paused/cancelled while the network call was in flight;
                        // never overwrite that status with a stale RUNNING snapshot.
                        val latestStatus = taskRepository.getTask(task.id)?.status
                        if (latestStatus == TaskStatus.PAUSED || latestStatus == TaskStatus.CANCELLED) {
                            throw CancellationException("任务已暂停或取消")
                        }
                        // Commit cues first, then the checkpoint, so resume is idempotent.
                        taskRepository.replaceChunkCues(task.id, chunk.index, cues)
                        val updated = lock.withLock {
                            completed.add(chunk.index)
                            val progress = 0.14f + 0.44f * completed.size.toFloat() / totalChunks
                            snapshot = snapshot.copy(
                                completedChunks = completed.toSet(),
                                stage = TaskStage.TRANSCRIBING,
                                progress = progress.coerceAtMost(0.58f),
                            )
                            taskRepository.saveTask(snapshot)
                            snapshot
                        }
                        onProgress(updated)
                    }
                }
            }
        }

        snapshot = snapshot.copy(
            stage = TaskStage.TRANSLATING,
            progress = maxOf(snapshot.progress, 0.58f),
        )
        taskRepository.saveTask(snapshot)
        onProgress(snapshot)
        return snapshot
    }

    private suspend fun translatePending(
        task: VideoTask,
        settings: AppSettings,
        onProgress: suspend (VideoTask) -> Unit,
    ): VideoTask {
        var snapshot = taskRepository.getTask(task.id) ?: task
        val allCues = taskRepository.getCues(task.id)
            .sortedWith(compareBy({ it.startMs }, { it.index }))
            .toMutableList()
        val pendingCues = allCues.filter { it.text.isNotBlank() && !it.isTranslated() }
        if (pendingCues.isEmpty()) {
            snapshot = snapshot.copy(stage = TaskStage.TRANSLATING, progress = maxOf(snapshot.progress, 0.94f))
            taskRepository.saveTask(snapshot)
            onProgress(snapshot)
            return snapshot
        }

        // Explicit same-language task: no API call, copy the source text.
        if (task.sourceLanguage != "auto" && task.sourceLanguage == task.targetLanguage) {
            pendingCues.forEach { cue ->
                val updated = cue.copy(translation = cue.text, status = CueStatus.TRANSLATED)
                taskRepository.updateCue(updated)
                replaceInList(allCues, updated)
            }
            snapshot = snapshot.copy(stage = TaskStage.TRANSLATING, progress = maxOf(snapshot.progress, 0.94f))
            taskRepository.saveTask(snapshot)
            onProgress(snapshot)
            return snapshot
        }

        val glossary = settings.parseGlossary()
        val customPrompt = settings.customTranslationPrompt
        val batches = pendingCues.chunked(BATCH_SIZE)
        batches.forEachIndexed { batchIndex, batch ->
            coroutineContext.ensureActive()
            val positionByCueId = allCues.withIndex().associate { (i, cue) -> cue.id to i }
            val firstPosition = positionByCueId[batch.first().id] ?: 0
            val contextSlice = allCues.subList(0, firstPosition)
            val contextSources = contextSlice.takeLast(5).map { it.text }
            val contextTranslations = contextSlice.takeLast(5).map { it.translation }
            val translatedByCueId = translateBatchAdaptive(
                task = task,
                cues = batch,
                contextSources = contextSources,
                contextTranslations = contextTranslations,
                glossary = glossary,
                customPrompt = customPrompt,
            )
            batch.forEach { cue ->
                val translation = translatedByCueId[cue.id]?.trim().orEmpty()
                if (translation.isNotEmpty()) {
                    val updated = cue.copy(translation = translation, status = CueStatus.TRANSLATED)
                    taskRepository.updateCue(updated)
                    replaceInList(allCues, updated)
                }
            }
            val progress = 0.58f + 0.36f * (batchIndex + 1).toFloat() / batches.size
            snapshot = snapshot.copy(stage = TaskStage.TRANSLATING, progress = progress.coerceAtMost(0.94f))
            taskRepository.saveTask(snapshot)
            onProgress(snapshot)
        }
        return snapshot
    }

    /**
     * Translates a cue batch through the gateway. If the provider reports truncated output
     * (e.g. Claude stop_reason=max_tokens or an OpenAI-compatible finish_reason=length that the
     * adapter could not split itself), halve the batch and retry each half with refreshed context.
     * This keeps long videos progressing instead of failing the whole task on one oversized batch.
     */
    private suspend fun translateBatchAdaptive(
        task: VideoTask,
        cues: List<SubtitleCue>,
        contextSources: List<String>,
        contextTranslations: List<String>,
        glossary: Map<String, String>,
        customPrompt: String,
    ): Map<Long, String> {
        if (cues.isEmpty()) return emptyMap()
        val request = TranslationRequest(
            items = cues.mapIndexed { i, cue -> TranslationInput(i + 1, cue.text) },
            sourceLanguage = task.sourceLanguage,
            targetLanguage = task.targetLanguage,
            contextBefore = contextSources.takeLast(5),
            contextTranslations = contextTranslations.takeLast(5),
            glossary = glossary,
            customPrompt = customPrompt,
        )
        try {
            val result = gateway.translate(request, task.translationProviderId, allowBackup = true)
            val latestStatus = taskRepository.getTask(task.id)?.status
            if (latestStatus == TaskStatus.PAUSED || latestStatus == TaskStatus.CANCELLED) {
                throw CancellationException("任务已暂停或取消")
            }
            val byId = result.items.associate { it.id to it.text }
            return cues.mapIndexedNotNull { i, cue ->
                val text = byId[i + 1]?.trim().orEmpty()
                if (text.isEmpty()) null else cue.id to text
            }.toMap()
        } catch (e: ProviderException) {
            if (cues.size > 1 && e.isBatchSplittable()) {
                val mid = cues.size / 2
                val leftCues = cues.subList(0, mid)
                val rightCues = cues.subList(mid, cues.size)
                val left = translateBatchAdaptive(task, leftCues, contextSources, contextTranslations, glossary, customPrompt)
                val rightSources = (contextSources + leftCues.map { it.text }).takeLast(5)
                val rightTranslations = (contextTranslations + leftCues.map { left[it.id].orEmpty() }).takeLast(5)
                val right = translateBatchAdaptive(task, rightCues, rightSources, rightTranslations, glossary, customPrompt)
                return left + right
            }
            throw e
        }
    }

    private fun ProviderException.isBatchSplittable(): Boolean {
        if (category == ErrorCategory.TRUNCATED) return true
        if (category != ErrorCategory.INVALID_RESPONSE) return false
        val text = message.orEmpty()
        return text.contains("截断") || text.contains("max_tokens") || text.contains("finish_reason=length") || text.contains("长度上限")
    }

    private fun replaceInList(list: MutableList<SubtitleCue>, updated: SubtitleCue) {
        val index = list.indexOfFirst { it.id == updated.id }
        if (index >= 0) list[index] = updated
    }

    private fun SubtitleCue.isTranslated(): Boolean =
        status == CueStatus.EDITED || (status == CueStatus.TRANSLATED && translation.isNotBlank())

    private suspend fun resolveProviderId(stored: Long?, kind: AiKind): Long {
        val storedConfig: ProviderConfig? = stored?.let { providerRepository.getById(it) }
        if (storedConfig != null && storedConfig.kind == kind &&
            (storedConfig.builtInDemo || storedConfig.hasKey)
        ) {
            return storedConfig.id
        }
        val active = providerRepository.getActive(kind)
            ?: throw ProviderException(ErrorCategory.CONFIG, "尚未启用${kind.labelZh}服务，请前往「AI 服务」配置")
        return active.id
    }

    private fun friendlyMessage(e: Throwable): String = when (e) {
        is ProviderException -> e.message ?: "AI 服务调用失败"
        is AudioExtractionException -> e.message ?: "音频提取失败"
        else -> "处理失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
    }

    companion object {
        const val BATCH_SIZE = 16
    }
}
