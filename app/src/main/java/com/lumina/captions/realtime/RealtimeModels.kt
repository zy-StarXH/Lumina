package com.lumina.captions.realtime

import com.lumina.captions.domain.model.CaptureMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class RealtimeStatus(val labelZh: String) {
    IDLE("待机"),
    STARTING("正在启动"),
    RUNNING("实时识别中"),
    PAUSED("已暂停"),
    STOPPING("正在结束"),
    ERROR("运行异常")
}

data class RealtimeSubtitle(
    val sequence: Long,
    val source: String,
    val translation: String = "",
    val isFinal: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val latencyMs: Long? = null,
    val translationError: String? = null,
)

data class RealtimeUiState(
    val status: RealtimeStatus = RealtimeStatus.IDLE,
    val message: String = "点击开始，授权后即可在悬浮窗查看双语字幕",
    val error: String? = null,
    val pipelineWarning: String? = null,
    val captureWarning: String? = null,
    val sourceLanguage: String = "auto",
    val targetLanguage: String = "zh",
    val captureMode: CaptureMode = CaptureMode.INTERNAL_AUDIO,
    val asrProviderName: String = "",
    val translationProviderName: String = "",
    val asrProviderId: Long? = null,
    val translationProviderId: Long? = null,
    val current: RealtimeSubtitle? = null,
    val history: List<RealtimeSubtitle> = emptyList(),
    val amplitude: Float = 0f,
    val isSpeaking: Boolean = false,
    val latencyMs: Long? = null,
    val overlayActive: Boolean = false,
    val startedAtElapsedMs: Long = 0L,
    val finalizedCount: Int = 0,
    val pendingChunks: Int = 0,
    val paused: Boolean = false,
) {
    val isActive: Boolean get() = status == RealtimeStatus.RUNNING || status == RealtimeStatus.PAUSED
    val warning: String? get() = pipelineWarning ?: captureWarning
}

/** Process-wide state shared by the foreground service, overlay window and Compose UI. */
object RealtimeStateBus {
    private val _state = MutableStateFlow(RealtimeUiState())
    val state: StateFlow<RealtimeUiState> = _state.asStateFlow()

    fun update(transform: (RealtimeUiState) -> RealtimeUiState) {
        _state.update(transform)
    }

    fun resetIdle() {
        _state.value = RealtimeUiState()
    }

    fun publishInterim(sequence: Long, segmentId: Long, source: String, translation: String?) {
        update { state ->
            if (!state.isActive || state.paused) return@update state
            val existing = state.current
            val sameSegment = existing != null && existing.sequence == sequence
            val keepTranslation = if (sameSegment && translation == null) existing?.translation.orEmpty() else translation.orEmpty()
            val keepError = if (sameSegment) existing?.translationError else null
            state.copy(
                current = RealtimeSubtitle(
                    sequence = sequence,
                    source = source,
                    translation = keepTranslation,
                    isFinal = false,
                    latencyMs = existing?.latencyMs?.takeIf { sameSegment },
                    translationError = keepError.takeIf { keepTranslation.isBlank() },
                ),
            )
        }
    }

    fun publishFinal(
        sequence: Long,
        source: String,
        translation: String,
        latencyMs: Long?,
        translationError: String? = null,
    ) {
        update { state ->
            if (!state.isActive) return@update state
            val item = RealtimeSubtitle(
                sequence = sequence,
                source = source,
                translation = translation,
                isFinal = true,
                latencyMs = latencyMs,
                translationError = translationError,
            )
            state.copy(
                current = item,
                history = (state.history + item).takeLast(40),
                latencyMs = latencyMs ?: state.latencyMs,
                finalizedCount = state.finalizedCount + 1,
            )
        }
    }
}
