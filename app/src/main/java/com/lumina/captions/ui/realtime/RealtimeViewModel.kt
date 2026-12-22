package com.lumina.captions.ui.realtime

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.CaptureMode
import com.lumina.captions.domain.model.OverlayConfig
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.realtime.RealtimeCaptionService
import com.lumina.captions.realtime.RealtimeStateBus
import com.lumina.captions.realtime.RealtimeUiState
import com.lumina.captions.ui.components.AudioMeter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RealtimeViewModel(container: AppContainer) : ViewModel() {
    private val settingsRepository = container.settingsRepository

    /** UI-facing state without the 20 Hz waveform amplitude, so the screen doesn't recompose at meter rate. */
    val state: StateFlow<RealtimeUiState> = RealtimeStateBus.state
        .map { it.copy(amplitude = 0f, isSpeaking = false) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RealtimeStateBus.state.value.copy(amplitude = 0f, isSpeaking = false))

    val meter: StateFlow<AudioMeter> = RealtimeStateBus.state
        .map { AudioMeter(amplitude = it.amplitude, isSpeaking = it.isSpeaking && !it.paused) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AudioMeter())

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val providers: StateFlow<List<ProviderConfig>> = container.providerRepository.providers

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun updateOverlay(transform: (OverlayConfig) -> OverlayConfig) {
        viewModelScope.launch { settingsRepository.updateOverlay(transform) }
    }

    fun setSubtitleMode(mode: SubtitleDisplayMode) {
        updateSettings { it.copy(subtitleMode = mode, overlay = it.overlay.copy(mode = mode)) }
    }

    fun setCaptureMode(mode: CaptureMode) {
        updateSettings { it.copy(captureMode = mode) }
    }

    fun setSourceLanguage(code: String) = updateSettings { it.copy(sourceLanguage = code) }

    fun setTargetLanguage(code: String) = updateSettings { it.copy(targetLanguage = code) }

    fun pause(context: Context) {
        RealtimeCaptionService.sendCommand(context, RealtimeCaptionService.ACTION_PAUSE)
    }

    fun resume(context: Context) {
        RealtimeCaptionService.sendCommand(context, RealtimeCaptionService.ACTION_RESUME)
    }

    fun stop(context: Context) {
        RealtimeCaptionService.stop(context)
    }
}
