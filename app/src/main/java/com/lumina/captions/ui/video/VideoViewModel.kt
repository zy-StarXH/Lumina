package com.lumina.captions.ui.video

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.provider.redactSecrets
import com.lumina.captions.util.ImportedVideoInfo
import com.lumina.captions.util.ImportBus
import com.lumina.captions.util.VideoMetadata
import com.lumina.captions.video.TaskScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ImportDraft(
    val info: ImportedVideoInfo,
    val sourceLanguage: String,
    val targetLanguage: String,
)

class VideoViewModel(private val container: AppContainer) : ViewModel() {
    private val appContext = container.appContext
    private val taskRepository = container.taskRepository
    private val providerRepository = container.providerRepository
    private val settingsRepository = container.settingsRepository
    private val scheduler = container.scheduler

    val tasks: StateFlow<List<VideoTask>> = taskRepository.tasks
    val providers: StateFlow<List<ProviderConfig>> = providerRepository.providers
    val settings: StateFlow<AppSettings> = settingsRepository.settings

    private val _draft = MutableStateFlow<ImportDraft?>(null)
    val draft: StateFlow<ImportDraft?> = _draft.asStateFlow()

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var lastThumbnailTemp: String? = null

    init {
        // Share-menu handoff may arrive before this screen's ViewModel exists.
        ImportBus.uri.value?.let { uri ->
            ImportBus.consume()
            onUriPicked(uri)
        }
    }

    fun onUriPicked(uri: Uri) {
        viewModelScope.launch {
            _importing.value = true
            clearDraftInternal(deleteThumbnail = true)
            try {
                VideoMetadata.takePersistablePermission(appContext, uri)
                val info = VideoMetadata.read(appContext, uri)
                if (info.durationMs <= 0L && info.mimeType.startsWith("video/")) {
                    _message.value = "已读取文件，但未获取到时长信息；仍可尝试生成字幕"
                }
                val settings = settingsRepository.settings.value
                val draft = ImportDraft(
                    info = info,
                    sourceLanguage = settings.sourceLanguage,
                    targetLanguage = settings.targetLanguage,
                )
                _draft.value = draft
                lastThumbnailTemp = info.thumbnailPath
            } catch (e: Exception) {
                _message.value = "读取视频信息失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
            } finally {
                _importing.value = false
            }
        }
    }

    fun updateDraftLanguages(source: String?, target: String?) {
        val current = _draft.value ?: return
        _draft.value = current.copy(
            sourceLanguage = source ?: current.sourceLanguage,
            targetLanguage = target ?: current.targetLanguage,
        )
    }

    fun clearDraft() {
        clearDraftInternal(deleteThumbnail = true)
    }

    private fun clearDraftInternal(deleteThumbnail: Boolean) {
        val old = _draft.value
        _draft.value = null
        val temp = lastThumbnailTemp
        lastThumbnailTemp = null
        if (deleteThumbnail && temp != null && old?.info?.thumbnailPath == temp) {
            runCatching { File(temp).delete() }
        }
    }

    fun startDraft() {
        val d = _draft.value ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val active = providers.value.filter { it.isActive }
                val asr = active.firstOrNull { it.kind == AiKind.ASR }
                val translation = active.firstOrNull { it.kind == AiKind.TRANSLATION }
                val info = d.info
                val taskId = taskRepository.createTask(
                    uri = info.uri.toString(),
                    displayName = info.displayName,
                    sizeBytes = info.sizeBytes,
                    durationMs = info.durationMs,
                    width = info.width,
                    height = info.height,
                    thumbnailPath = info.thumbnailPath,
                    mimeType = info.mimeType,
                    sourceLanguage = d.sourceLanguage,
                    targetLanguage = d.targetLanguage,
                    asrProviderId = asr?.id,
                    translationProviderId = translation?.id,
                )
                taskRepository.attachThumbnail(taskId, info.thumbnailPath)
                lastThumbnailTemp = null
                _draft.value = null
                scheduler.enqueue(taskId)
                _message.value = "已加入后台队列，可在任务卡片或通知栏查看进度"
            } catch (e: Exception) {
                _message.value = "创建任务失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun pauseTask(task: VideoTask) {
        viewModelScope.launch {
            scheduler.cancel(task.id)
            taskRepository.updateTaskStatus(task.id, TaskStatus.PAUSED)
            _message.value = "已暂停「${task.displayName}」，已完成的片段会保留"
        }
    }

    fun cancelTask(task: VideoTask) {
        viewModelScope.launch {
            scheduler.cancel(task.id)
            taskRepository.updateTaskStatus(task.id, TaskStatus.CANCELLED)
            taskRepository.deleteAllCues(task.id)
            withContext(Dispatchers.IO) { taskRepository.clearAudio(task.id) }
            _message.value = "已取消「${task.displayName}」并清理临时音频"
        }
    }

    fun resumeTask(task: VideoTask) {
        viewModelScope.launch {
            taskRepository.updateTaskStatus(task.id, TaskStatus.QUEUED, null)
            scheduler.enqueue(task.id)
            _message.value = "已继续处理「${task.displayName}」"
        }
    }

    fun retryTask(task: VideoTask) {
        viewModelScope.launch {
            if (task.status == TaskStatus.CANCELLED) {
                taskRepository.deleteAllCues(task.id)
                withContext(Dispatchers.IO) { taskRepository.clearAudio(task.id) }
            }
            taskRepository.updateTaskStatus(task.id, TaskStatus.QUEUED, null)
            scheduler.enqueue(task.id)
            _message.value = if (task.completedChunks.isEmpty()) "已重新开始「${task.displayName}」"
            else "已从断点继续「${task.displayName}」"
        }
    }

    fun deleteTask(task: VideoTask) {
        viewModelScope.launch {
            scheduler.cancel(task.id)
            taskRepository.deleteTask(task.id)
            _message.value = "已删除「${task.displayName}」及临时文件"
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
