package com.lumina.captions.ui.editor

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.audio.AudioClipExtractor
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.CueStatus
import com.lumina.captions.domain.model.SubtitleCue
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.domain.subtitle.ExportContent
import com.lumina.captions.domain.subtitle.ExportFormat
import com.lumina.captions.domain.subtitle.SubtitleFormatter
import com.lumina.captions.provider.redactSecrets
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.translate.TranslationInput
import com.lumina.captions.provider.translate.TranslationRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class EditorViewModel(
    private val container: AppContainer,
    private val taskId: Long,
) : ViewModel() {
    private val taskRepository = container.taskRepository
    private val settingsRepository = container.settingsRepository
    private val gateway = container.gateway
    private val appContext = container.appContext

    val task: StateFlow<VideoTask?> = taskRepository.observeTask(taskId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val cues: StateFlow<List<SubtitleCue>> = taskRepository.observeCues(taskId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busyCueId = MutableStateFlow<Long?>(null)
    val busyCueId: StateFlow<Long?> = _busyCueId.asStateFlow()

    private val _exporting = MutableStateFlow(false)
    val exporting: StateFlow<Boolean> = _exporting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun consumeMessage() {
        _message.value = null
    }

    fun updateSubtitleOffset(offsetMs: Long) {
        viewModelScope.launch {
            taskRepository.updateSubtitleOffset(taskId, offsetMs)
        }
    }


    fun saveCue(
        cue: SubtitleCue,
        startMs: Long,
        endMs: Long,
        sourceText: String,
        translationText: String,
    ) {
        if (startMs < 0 || endMs <= startMs) {
            _message.value = "时间轴无效：结束时间必须晚于开始时间"
            return
        }
        if (sourceText.isBlank()) {
            _message.value = "原文字幕不能为空"
            return
        }
        viewModelScope.launch {
            try {
                taskRepository.updateCue(
                    cue.copy(
                        startMs = startMs,
                        endMs = endMs,
                        text = sourceText.trim(),
                        translation = translationText.trim(),
                        status = CueStatus.EDITED,
                    )
                )
                _message.value = "已保存该句字幕"
            } catch (e: Exception) {
                _message.value = "保存失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
            }
        }
    }

    fun retranslateCue(cue: SubtitleCue) {
        if (_busyCueId.value != null) return
        viewModelScope.launch {
            _busyCueId.value = cue.id
            try {
                val task = taskRepository.getTask(taskId) ?: error("任务不存在")
                val allCues = taskRepository.getCues(taskId).sortedWith(compareBy({ it.startMs }, { it.index }))
                val translated = translateSingle(task, cue, allCues)
                taskRepository.updateCue(cue.copy(translation = translated, status = CueStatus.EDITED))
                _message.value = "已重新翻译该句"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "重新翻译失败：${friendlyMessage(e)}"
            } finally {
                _busyCueId.value = null
            }
        }
    }

    fun retranscribeCue(cue: SubtitleCue) {
        if (_busyCueId.value != null) return
        viewModelScope.launch {
            _busyCueId.value = cue.id
            val clipDir = File(appContext.cacheDir, "editor_clip")
            val wav = File(clipDir, "cue_${cue.id}_${System.nanoTime()}.wav")
            try {
                val task = taskRepository.getTask(taskId) ?: error("任务不存在")
                val allCues = taskRepository.getCues(taskId).sortedWith(compareBy({ it.startMs }, { it.index }))
                val clipStart = (cue.startMs - 150L).coerceAtLeast(0L)
                val clipEnd = (cue.endMs + 150L).coerceAtMost(cue.endMs + 400L)
                val clipDuration = AudioClipExtractor(appContext).extract(Uri.parse(task.uri), wav, clipStart, clipEnd)
                val position = allCues.indexOfFirst { it.id == cue.id }
                val previousText = if (position > 0) {
                    allCues.subList(0, position).takeLast(3).joinToString(" ") { it.text }.takeLast(400)
                } else ""
                val result = gateway.transcribe(
                    request = AsrRequest(
                        audioFile = wav,
                        languageCode = task.sourceLanguage,
                        durationMs = clipDuration,
                        sequence = cue.index,
                        prompt = previousText.ifBlank { null },
                    ),
                    providerId = task.asrProviderId,
                    allowBackup = true,
                )
                val localStart = (cue.startMs - clipStart).coerceAtLeast(0L)
                val localEnd = (cue.endMs - clipStart).coerceAtLeast(localStart + 100L)
                val overlapping = result.segments.filter { it.endMs > localStart && it.startMs < localEnd }
                val chosen = if (overlapping.isNotEmpty()) overlapping else result.segments
                val newText = chosen.map { it.text.trim() }.filter { it.isNotEmpty() }.joinToString(" ").trim()
                if (newText.isEmpty()) {
                    _message.value = "没有识别到该句的语音内容，原文保持不变"
                    return@launch
                }
                var updated = cue.copy(text = newText, status = CueStatus.EDITED)
                taskRepository.updateCue(updated)
                _message.value = "已重新识别原文，正在更新译文…"
                try {
                    val translated = translateSingle(task, updated, allCues)
                    updated = updated.copy(translation = translated, status = CueStatus.EDITED)
                    taskRepository.updateCue(updated)
                    _message.value = "已重新识别并翻译该句"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _message.value = "原文已更新，但重新翻译失败：${friendlyMessage(e)}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "重新识别失败：${friendlyMessage(e)}"
            } finally {
                runCatching { wav.delete() }
                runCatching { if (clipDir.listFiles()?.isEmpty() == true) clipDir.delete() }
                _busyCueId.value = null
            }
        }
    }

    private suspend fun translateSingle(task: VideoTask, cue: SubtitleCue, allCues: List<SubtitleCue>): String {
        val position = allCues.indexOfFirst { it.id == cue.id }
        val before = if (position > 0) allCues.subList(0, position).takeLast(3) else emptyList()
        val settings = settingsRepository.settings.value
        val request = TranslationRequest(
            items = listOf(TranslationInput(1, cue.text)),
            sourceLanguage = task.sourceLanguage,
            targetLanguage = task.targetLanguage,
            contextBefore = before.map { it.text },
            contextTranslations = before.map { it.translation }.filter { it.isNotBlank() },
            glossary = settings.parseGlossary(),
            customPrompt = settings.customTranslationPrompt,
        )
        val result = gateway.translate(request, providerId = task.translationProviderId, allowBackup = true)
        return result.items.firstOrNull { it.id == 1 }?.text?.trim().orEmpty().ifBlank { error("翻译服务返回了空结果") }
    }

    fun writeExport(
        resolver: ContentResolver,
        uri: Uri,
        format: ExportFormat,
        content: ExportContent,
    ) {
        viewModelScope.launch {
            _exporting.value = true
            try {
                val list = cues.value
                val offsetMs = task.value?.subtitleOffsetMs ?: 0L
                val text = SubtitleFormatter.build(list, format, content, offsetMs = offsetMs)
                if (text.isBlank()) {
                    _message.value = "当前内容模式下没有可导出的字幕（译文为空时请先翻译或选择双语/原文）"
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    val stream = resolver.openOutputStream(uri, "wt") ?: error("无法打开导出文件")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                }
                _message.value = "已导出 ${format.labelZh}（${content.labelZh}），共 ${SubtitleFormatter.visibleCues(list, content, offsetMs).size} 条"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "导出失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
            } finally {
                _exporting.value = false
            }
        }
    }

    private fun friendlyMessage(e: Throwable): String =
        redactSecrets(e.message ?: e.javaClass.simpleName).take(160)
}
