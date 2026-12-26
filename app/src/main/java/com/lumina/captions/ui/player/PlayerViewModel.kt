package com.lumina.captions.ui.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.SubtitleCue
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.util.VideoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerViewModel(
    private val container: AppContainer,
    private val taskId: Long,
) : ViewModel() {
    private val taskRepository = container.taskRepository

    val task: StateFlow<VideoTask?> = taskRepository.observeTask(taskId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val cues: StateFlow<List<SubtitleCue>> = taskRepository.observeCues(taskId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val sortedCues: StateFlow<List<SubtitleCue>> = cues
        .map { list -> if (list.zipWithNext().all { (a, b) -> a.startMs <= b.startMs }) list else list.sortedBy { it.startMs } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _subtitleMode = MutableStateFlow(container.settingsRepository.settings.value.subtitleMode)
    val subtitleMode: StateFlow<SubtitleDisplayMode> = _subtitleMode.asStateFlow()

    /** Preset multipliers applied on top of base sp sizes. */
    private val _fontScale = MutableStateFlow(1.0f)
    val fontScale: StateFlow<Float> = _fontScale.asStateFlow()

    /** 0 = 黑底白字半透明胶囊（默认）, 1 = 无底色白字描边, 2 = 白底黑字半透明胶囊 */
    private val _subtitleBgStyle = MutableStateFlow(0)
    val subtitleBgStyle: StateFlow<Int> = _subtitleBgStyle.asStateFlow()

    /** When task is still generating subtitles, pause/resume generation together with playback. */
    private val _pauseGenerationWithPlayer = MutableStateFlow(true)
    val pauseGenerationWithPlayer: StateFlow<Boolean> = _pauseGenerationWithPlayer.asStateFlow()

    private val _sourceReachable = MutableStateFlow(true)
    val sourceReachable: StateFlow<Boolean> = _sourceReachable.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        checkSourceReachable()
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun setSubtitleMode(mode: SubtitleDisplayMode) {
        _subtitleMode.value = mode
    }

    fun cycleFontScale() {
        val presets = listOf(0.85f, 1.0f, 1.2f, 1.4f)
        val idx = presets.indexOfFirst { kotlin.math.abs(it - _fontScale.value) < 0.01f }
        _fontScale.value = presets[(idx + 1).coerceAtLeast(0) % presets.size]
    }

    fun setFontScale(scale: Float) {
        _fontScale.value = scale.coerceIn(0.85f, 1.4f)
    }

    fun fontScaleLabel(): String = when {
        _fontScale.value < 0.9f -> "小"
        _fontScale.value < 1.1f -> "标准"
        _fontScale.value < 1.3f -> "大"
        else -> "超大"
    }

    fun cycleSubtitleBgStyle() {
        _subtitleBgStyle.value = (_subtitleBgStyle.value + 1) % 3
    }

    fun setSubtitleBgStyle(style: Int) {
        _subtitleBgStyle.value = style.coerceIn(0, 2)
    }

    fun setPauseGenerationWithPlayer(enabled: Boolean) {
        _pauseGenerationWithPlayer.value = enabled
        if (!enabled) return
        // Re-sync immediately if player is currently paused and task still running.
        val t = task.value ?: return
        if (t.status == TaskStatus.RUNNING || t.status == TaskStatus.QUEUED) {
            viewModelScope.launch { syncGenerationWithPlayback(false) }
        }
    }

    fun checkSourceReachable() {
        val uriStr = task.value?.uri ?: return
        viewModelScope.launch {
            _sourceReachable.value = isUriReadable(uriStr)
        }
    }

    private suspend fun isUriReadable(uriStr: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriStr)
            container.appContext.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun updateSubtitleOffset(offsetMs: Long) {
        viewModelScope.launch {
            taskRepository.updateSubtitleOffset(taskId, offsetMs)
        }
    }

    fun adjustSubtitleOffset(deltaMs: Long) {
        val current = task.value?.subtitleOffsetMs ?: 0L
        updateSubtitleOffset((current + deltaMs).coerceIn(-60_000L, 60_000L))
    }

    fun savePosition(positionMs: Long) {
        viewModelScope.launch(NonCancellable) {
            runCatching { taskRepository.updateLastPosition(taskId, positionMs.coerceAtLeast(0L)) }
        }
    }

    /**
     * Keeps the unfinished subtitle task aligned with playback when the toggle is on:
     * paused/stopped playback pauses generation (saving quota), playback resumes generation.
     */
    suspend fun syncGenerationWithPlayback(isPlaying: Boolean) {
        val t = task.value ?: return
        if (!_pauseGenerationWithPlayer.value || t.status == TaskStatus.COMPLETED) return
        when {
            isPlaying && t.status == TaskStatus.PAUSED -> {
                taskRepository.updateTaskStatus(t.id, TaskStatus.QUEUED, null)
                container.scheduler.enqueue(t.id)
            }
            !isPlaying && (t.status == TaskStatus.RUNNING || t.status == TaskStatus.QUEUED) -> {
                container.scheduler.cancel(t.id)
                taskRepository.updateTaskStatus(t.id, TaskStatus.PAUSED)
            }
        }
    }

    /** Rebinds a moved or permission-expired source video while keeping all generated cues. */
    fun rebindVideo(uri: Uri) {
        viewModelScope.launch {
            try {
                VideoMetadata.takePersistablePermission(container.appContext, uri)
                val info = withContext(Dispatchers.IO) { VideoMetadata.read(container.appContext, uri) }
                taskRepository.updateTaskUri(taskId, info.uri.toString(), info.sizeBytes)
                val reachable = isUriReadable(info.uri.toString())
                _sourceReachable.value = reachable
                _message.value = if (reachable) "已重新绑定视频文件，原有字幕保留" else "已更新文件地址，但仍无法读取该文件"
            } catch (e: Exception) {
                _message.value = "重新绑定失败：${e.message ?: e.javaClass.simpleName}"
            }
        }
    }
}
