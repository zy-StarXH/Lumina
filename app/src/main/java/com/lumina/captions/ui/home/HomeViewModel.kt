package com.lumina.captions.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.realtime.RealtimeStateBus
import com.lumina.captions.realtime.RealtimeUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
    val settings: AppSettings = AppSettings(),
    val asrActive: ProviderConfig? = null,
    val translationActive: ProviderConfig? = null,
    val tasks: List<VideoTask> = emptyList(),
    val realtime: RealtimeUiState = RealtimeUiState(),
    val monthCostUsd: Double = 0.0,
    val totalTasks: Int = 0,
)

class HomeViewModel(container: AppContainer) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = combine(
        container.settingsRepository.settings,
        container.providerRepository.providers,
        container.taskRepository.tasks,
        RealtimeStateBus.state,
        container.usageRepository.records,
    ) { settings, providers, tasks, realtime, usage ->
        val summary = container.usageRepository.summarize(usage)
        HomeUiState(
            settings = settings,
            asrActive = providers.firstOrNull { it.kind == AiKind.ASR && it.isActive },
            translationActive = providers.firstOrNull { it.kind == AiKind.TRANSLATION && it.isActive },
            tasks = tasks,
            realtime = realtime,
            monthCostUsd = summary.monthCostUsd,
            totalTasks = tasks.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}
