package com.lumina.captions.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.OverlayConfig
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.UsageSummary
import com.lumina.captions.provider.redactSecrets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val usage: UsageSummary = UsageSummary(),
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val settingsRepository = container.settingsRepository
    private val usageRepository = container.usageRepository

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        usageRepository.records,
    ) { settings, records ->
        SettingsUiState(settings = settings, usage = usageRepository.summarize(records))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun updateOverlay(transform: (OverlayConfig) -> OverlayConfig) {
        viewModelScope.launch { settingsRepository.updateOverlay(transform) }
    }

    fun clearUsage() {
        viewModelScope.launch {
            usageRepository.clear()
            _message.value = "已清除用量与费用估算记录"
        }
    }

    fun clearAllKeys() {
        viewModelScope.launch {
            try {
                container.providerRepository.clearAllApiKeys()
                _message.value = "已清除全部 API Key 与 Keystore 密钥；当前服务已切回离线演示模式"
            } catch (e: Exception) {
                _message.value = "清除密钥失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
            }
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            settingsRepository.reset()
            _message.value = "已恢复默认设置"
        }
    }

    fun cleanupTemporaryFiles() {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                var count = 0
                val tasks = container.taskRepository.tasks.value
                tasks.filter { it.status == TaskStatus.COMPLETED || it.status == TaskStatus.CANCELLED || it.status == TaskStatus.FAILED }
                    .forEach { task ->
                        val dir = File(container.appContext.filesDir, "tasks/${task.id}/audio")
                        if (dir.exists()) {
                            if (dir.deleteRecursively()) count++
                        }
                    }
                listOf("realtime_tmp", "editor_clip").forEach { name ->
                    val dir = File(container.appContext.cacheDir, name)
                    if (dir.exists() && dir.deleteRecursively()) count++
                }
                container.appContext.cacheDir.listFiles { file ->
                    file.name.startsWith("thumb_import_")
                }?.forEach { file ->
                    if (file.delete()) count++
                }
                // Remove orphan task directories whose task no longer exists in Room.
                val validIds = tasks.map { it.id }.toSet()
                File(container.appContext.filesDir, "tasks").listFiles()?.forEach { dir ->
                    val id = dir.name.toLongOrNull()
                    if (id != null && id !in validIds) {
                        // Keep only if an in-flight task could be created between snapshot and cleanup.
                        if (dir.deleteRecursively()) count++
                    }
                }
                count
            }
            _message.value = "已清理临时音频与缓存（$removed 项）；字幕与任务记录不受影响"
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
