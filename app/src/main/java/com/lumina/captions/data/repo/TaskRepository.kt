package com.lumina.captions.data.repo

import android.content.Context
import com.lumina.captions.data.db.SubtitleCueDao
import com.lumina.captions.data.db.SubtitleCueEntity
import com.lumina.captions.data.db.VideoTaskDao
import com.lumina.captions.data.db.VideoTaskEntity
import com.lumina.captions.domain.model.CueStatus
import com.lumina.captions.domain.model.SubtitleCue
import com.lumina.captions.domain.model.TaskStage
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File

class TaskRepository(
    private val taskDao: VideoTaskDao,
    private val cueDao: SubtitleCueDao,
    context: Context,
    scope: CoroutineScope,
) {
    private val appContext = context.applicationContext

    val tasks: StateFlow<List<VideoTask>> = taskDao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun observeTask(id: Long): Flow<VideoTask?> = taskDao.observeById(id).map { it?.toDomain() }

    fun observeCues(taskId: Long): Flow<List<SubtitleCue>> =
        cueDao.observeByTask(taskId).map { list -> list.map { it.toDomain() } }

    suspend fun createTask(
        uri: String,
        displayName: String,
        sizeBytes: Long,
        durationMs: Long,
        width: Int,
        height: Int,
        thumbnailPath: String?,
        mimeType: String,
        sourceLanguage: String,
        targetLanguage: String,
        asrProviderId: Long?,
        translationProviderId: Long?,
    ): Long {
        val now = System.currentTimeMillis()
        return taskDao.insert(
            VideoTaskEntity(
                uri = uri,
                displayName = displayName,
                sizeBytes = sizeBytes,
                durationMs = durationMs,
                width = width,
                height = height,
                thumbnailPath = thumbnailPath,
                mimeType = mimeType,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                asrProviderId = asrProviderId,
                translationProviderId = translationProviderId,
                status = TaskStatus.QUEUED.name,
                stage = TaskStage.QUEUED.name,
                progress = 0f,
                errorMessage = null,
                chunkCount = 0,
                completedChunksJson = "",
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun getTask(id: Long): VideoTask? = taskDao.getById(id)?.toDomain()

    suspend fun saveTask(task: VideoTask) {
        taskDao.update(task.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun updateTaskStatus(id: Long, status: TaskStatus, error: String? = null) {
        taskDao.updateStatus(id, status.name, error, System.currentTimeMillis())
    }

    suspend fun getUnfinished(): List<VideoTask> = taskDao.getUnfinished().map { it.toDomain() }

    suspend fun deleteTask(id: Long) {
        taskDao.deleteById(id)
        cleanupFiles(id)
    }

    /** Removes all generated audio and thumbnails for a task. Safe to call repeatedly. */
    fun cleanupFiles(id: Long) {
        runCatching { File(appContext.filesDir, "tasks/$id").deleteRecursively() }
        runCatching { File(appContext.cacheDir, "thumb_$id.jpg").delete() }
    }

    /** Deletes extracted audio only (used when cancelling a task while keeping its card/thumbnail). */
    fun clearAudio(id: Long) {
        runCatching { File(appContext.filesDir, "tasks/$id/audio").deleteRecursively() }
    }

    fun taskAudioDir(id: Long): File = File(appContext.filesDir, "tasks/$id/audio").apply { mkdirs() }

    fun taskDir(id: Long): File = File(appContext.filesDir, "tasks/$id").apply { mkdirs() }

    suspend fun getCues(taskId: Long): List<SubtitleCue> = cueDao.getByTask(taskId).map { it.toDomain() }

    suspend fun getCue(cueId: Long): SubtitleCue? = cueDao.getById(cueId)?.toDomain()

    suspend fun insertCues(cues: List<SubtitleCue>) {
        if (cues.isEmpty()) return
        cueDao.insertAll(cues.map { it.toEntity() })
    }

    suspend fun replaceCuesFromIndex(taskId: Long, fromIndex: Int, cues: List<SubtitleCue>) {
        cueDao.deleteFromIndex(taskId, fromIndex)
        insertCues(cues)
    }

    /** Idempotent per-chunk persistence used by the resumable video pipeline. */
    suspend fun replaceChunkCues(taskId: Long, chunkIndex: Int, cues: List<SubtitleCue>) {
        cueDao.deleteRange(taskId, chunkIndex * CHUNK_INDEX_STRIDE, (chunkIndex + 1) * CHUNK_INDEX_STRIDE - 1)
        insertCues(cues)
    }

    suspend fun deleteAllCues(taskId: Long) {
        cueDao.deleteByTask(taskId)
    }

    /** Moves an imported thumbnail to its stable per-task path and updates the task row. */
    suspend fun attachThumbnail(taskId: Long, tempPath: String?): String? {
        if (tempPath.isNullOrBlank()) return null
        val source = File(tempPath)
        if (!source.exists()) return null
        val dest = File(appContext.cacheDir, "thumb_$taskId.jpg")
        return try {
            if (source != dest) {
                dest.delete()
                if (!source.renameTo(dest)) {
                    source.copyTo(dest, overwrite = true)
                    source.delete()
                }
            }
            val task = taskDao.getById(taskId) ?: return dest.absolutePath
            taskDao.update(task.copy(thumbnailPath = dest.absolutePath, updatedAt = System.currentTimeMillis()))
            dest.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    suspend fun updateCue(cue: SubtitleCue) {
        cueDao.update(cue.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun deleteCue(cueId: Long) = cueDao.deleteById(cueId)

    suspend fun updateCueTranslation(cueId: Long, translation: String, status: CueStatus) {
        cueDao.updateTranslation(cueId, translation, status.name, System.currentTimeMillis())
    }

    suspend fun cueCount(taskId: Long): Int = cueDao.countByTask(taskId)

    suspend fun updateLastPosition(taskId: Long, positionMs: Long) {
        taskDao.updateLastPosition(taskId, positionMs.coerceAtLeast(0L), System.currentTimeMillis())
    }

    suspend fun updateSubtitleOffset(taskId: Long, offsetMs: Long) {
        taskDao.updateSubtitleOffset(taskId, offsetMs.coerceIn(-60_000L, 60_000L), System.currentTimeMillis())
    }

    suspend fun updateTaskUri(taskId: Long, uri: String, sizeBytes: Long) {
        taskDao.updateUri(taskId, uri, sizeBytes.coerceAtLeast(0L), System.currentTimeMillis())
    }

    private fun VideoTaskEntity.toDomain(): VideoTask = VideoTask(
        id = id,
        uri = uri,
        displayName = displayName,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        width = width,
        height = height,
        thumbnailPath = thumbnailPath,
        mimeType = mimeType,
        sourceLanguage = sourceLanguage,
        targetLanguage = targetLanguage,
        asrProviderId = asrProviderId,
        translationProviderId = translationProviderId,
        status = runCatching { TaskStatus.valueOf(status) }.getOrDefault(TaskStatus.QUEUED),
        stage = runCatching { TaskStage.valueOf(stage) }.getOrDefault(TaskStage.QUEUED),
        progress = progress,
        errorMessage = errorMessage,
        chunkCount = chunkCount,
        completedChunks = parseChunks(completedChunksJson),
        subtitleOffsetMs = subtitleOffsetMs,
        lastPositionMs = lastPositionMs,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun VideoTask.toEntity(): VideoTaskEntity = VideoTaskEntity(
        id = id,
        uri = uri,
        displayName = displayName,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        width = width,
        height = height,
        thumbnailPath = thumbnailPath,
        mimeType = mimeType,
        sourceLanguage = sourceLanguage,
        targetLanguage = targetLanguage,
        asrProviderId = asrProviderId,
        translationProviderId = translationProviderId,
        status = status.name,
        stage = stage.name,
        progress = progress,
        errorMessage = errorMessage,
        chunkCount = chunkCount,
        completedChunksJson = completedChunks.sorted().joinToString(","),
        subtitleOffsetMs = subtitleOffsetMs,
        lastPositionMs = lastPositionMs,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun SubtitleCueEntity.toDomain(): SubtitleCue = SubtitleCue(
        id = id,
        taskId = taskId,
        index = cueIndex,
        startMs = startMs,
        endMs = endMs,
        text = text,
        translation = translation,
        status = runCatching { CueStatus.valueOf(status) }.getOrDefault(CueStatus.TRANSCRIBED),
        updatedAt = updatedAt,
    )

    private fun SubtitleCue.toEntity(): SubtitleCueEntity = SubtitleCueEntity(
        id = id,
        taskId = taskId,
        cueIndex = index,
        startMs = startMs,
        endMs = endMs,
        text = text,
        translation = translation,
        status = status.name,
        updatedAt = updatedAt,
    )

    private fun parseChunks(raw: String): Set<Int> = raw.split(',')
        .mapNotNull { it.trim().toIntOrNull() }
        .toSet()

    companion object {
        /** Each audio chunk owns cue indices [chunk*1000, chunk*1000+999]. */
        const val CHUNK_INDEX_STRIDE = 1000
    }
}
