package com.lumina.captions.realtime

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.lumina.captions.BuildConfig
import com.lumina.captions.LuminaApp
import com.lumina.captions.audio.FinalReason
import com.lumina.captions.audio.OnlineVadSegmenter
import com.lumina.captions.audio.SpeechChunk
import com.lumina.captions.audio.WavUtils
import com.lumina.captions.audio.pcm16Rms
import com.lumina.captions.data.prefs.SettingsRepository
import com.lumina.captions.data.repo.ProviderRepository
import com.lumina.captions.di.AppContainer
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.CaptureMode
import com.lumina.captions.domain.model.PerformanceMode
import com.lumina.captions.domain.model.RealtimeLatencyProfile
import com.lumina.captions.overlay.OverlayRenderState
import com.lumina.captions.overlay.SubtitleOverlayController
import com.lumina.captions.provider.AiGateway
import com.lumina.captions.provider.redactSecrets
import com.lumina.captions.util.NotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Foreground service for live captions. Strict Android 14+ ordering is respected:
 *   visible Activity obtains user consent -> startForegroundService -> startForeground(type=…)
 *   -> getMediaProjection -> registerCallback -> AudioPlaybackCapture/AudioRecord.
 * It owns capture, VAD, AI pipeline, overlay window and the ongoing notification.
 */
class RealtimeCaptionService : Service() {

    private lateinit var container: AppContainer
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var providerRepository: ProviderRepository
    private lateinit var gateway: AiGateway

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val overlayController by lazy {
        SubtitleOverlayController(
            context = this,
            onPatchConfig = { updated -> mainScope.launch { settingsRepository.updateOverlay { updated } } },
            onTogglePause = { togglePause() },
        )
    }

    private var captureJob: Job? = null
    private var pipeline: RealtimePipeline? = null
    private var capture: RealtimeAudioCapture? = null
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var stopJob: Job? = null
    private var externalMonitor: ExternalPlaybackMonitor? = null
    @Volatile
    private var lastLoudElapsedMs = 0L

    @Volatile
    private var generation = 0

    @Volatile
    private var paused = false

    @Volatile
    private var vadResetRequested = false

    @Volatile
    private var running = false

    @Volatile
    private var starting = false

    @Volatile
    private var isForeground = false

    @Volatile
    private var currentMode: CaptureMode = CaptureMode.INTERNAL_AUDIO

    private var lastSettings: AppSettings = AppSettings()

    override fun onCreate() {
        super.onCreate()
        val app = applicationContext as LuminaApp
        container = app.container
        settingsRepository = container.settingsRepository
        providerRepository = container.providerRepository
        gateway = container.gateway

        // Live-apply overlay style/position/callbacks changes from Settings/Realtime UI.
        mainScope.launch {
            settingsRepository.settings.collect { settings ->
                lastSettings = settings
                overlayController.updateConfig(settings.overlay)
                overlayController.updateAnimationOptions(
                    reduceMotion = settings.reduceMotion || settings.performanceMode == PerformanceMode.POWER_SAVER,
                    powerSaver = settings.performanceMode == PerformanceMode.POWER_SAVER,
                )
            }
        }
        // Overlay content updates (including waveform amplitude) without touching notification.
        mainScope.launch {
            RealtimeStateBus.state.collect { state ->
                overlayController.updateRender(state.toOverlayRender())
            }
        }
        // Notifications only update on meaningful changes, never at waveform frame rate.
        mainScope.launch {
            RealtimeStateBus.state
                .map { state ->
                    listOf(
                        state.status, state.paused, state.current, state.pipelineWarning,
                        state.captureWarning, state.error, state.captureMode, state.autoPaused,
                    )
                }
                .distinctUntilChanged()
                .collect {
                    if (isForeground) refreshNotification()
                }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> {
                generation++
                stopJob?.cancel()
                forceCleanup()
                isForeground = false
                runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
                RealtimeStateBus.resetIdle()
                stopSelf()
            }
            ACTION_TOGGLE_PAUSE -> {
                if (running) togglePause() else stopSelf()
            }
            ACTION_PAUSE -> {
                if (running) setPaused(true)
            }
            ACTION_RESUME -> {
                if (running) setPaused(false)
            }
            else -> if (!running && !starting) stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayController.onConfigurationChanged()
    }

    override fun onDestroy() {
        val wasActive = running || starting
        generation++
        stopJob?.cancel()
        forceCleanup()
        isForeground = false
        if (wasActive && RealtimeStateBus.state.value.status != RealtimeStatus.ERROR) {
            RealtimeStateBus.resetIdle()
        }
        mainScope.cancel()
        super.onDestroy()
    }

    private fun handleStart(intent: Intent) {
        val mode = runCatching {
            CaptureMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: CaptureMode.INTERNAL_AUDIO.name)
        }.getOrDefault(CaptureMode.INTERNAL_AUDIO)
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData: Intent? = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)

        val hasRecordPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasRecordPermission) {
            RealtimeStateBus.update {
                it.copy(
                    status = RealtimeStatus.ERROR,
                    error = "缺少录音权限：内部音频采集与麦克风模式都需要「录音」权限，请在权限引导中授权后重试",
                    message = "缺少录音权限",
                )
            }
            stopSelf()
            return
        }
        if (mode == CaptureMode.INTERNAL_AUDIO && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            RealtimeStateBus.update {
                it.copy(
                    status = RealtimeStatus.ERROR,
                    error = "Android 10 以下不支持内部音频采集，请切换为麦克风模式",
                    message = "系统版本不支持内部音频采集",
                )
            }
            stopSelf()
            return
        }
        if (mode == CaptureMode.INTERNAL_AUDIO && (resultCode == 0 || resultData == null)) {
            RealtimeStateBus.update {
                it.copy(
                    status = RealtimeStatus.ERROR,
                    error = "未获得屏幕/音频捕获授权，请重新点击开始并允许录制或投射",
                    message = "未授权音频捕获",
                )
            }
            stopSelf()
            return
        }

        val startGeneration = ++generation
        stopJob?.cancel()
        forceCleanup()
        currentMode = mode
        paused = false
        starting = true
        running = false
        RealtimeStateBus.update {
            it.copy(
                status = RealtimeStatus.STARTING,
                message = if (mode == CaptureMode.INTERNAL_AUDIO) "正在启动内部音频采集…" else "正在启动麦克风采集…",
                error = null,
                pipelineWarning = null,
                captureWarning = null,
                captureMode = mode,
                paused = false,
                current = null,
                history = emptyList(),
                amplitude = 0f,
                isSpeaking = false,
                latencyMs = null,
                overlayActive = false,
                finalizedCount = 0,
            )
        }
        if (!startForegroundNow(mode)) {
            starting = false
            stopSelf()
            return
        }
        mainScope.launch {
            startSession(startGeneration, mode, resultCode, resultData)
        }
    }

    private fun startForegroundNow(mode: CaptureMode): Boolean {
        val notification = NotificationHelper.realtimeNotification(this, RealtimeStateBus.state.value)
        val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (mode == CaptureMode.INTERNAL_AUDIO) {
                // Declaring both enables an in-session microphone fallback while the UI is visible.
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NotificationHelper.REALTIME_NOTIFICATION_ID, notification, types)
            isForeground = true
            true
        } catch (e: Exception) {
            isForeground = false
            RealtimeStateBus.update {
                it.copy(
                    status = RealtimeStatus.ERROR,
                    error = "无法启动实时字幕前台服务：${redactSecrets(e.message ?: e.javaClass.simpleName)}",
                )
            }
            false
        }
    }

    private suspend fun startSession(
        startGeneration: Int,
        mode: CaptureMode,
        resultCode: Int,
        resultData: Intent?,
    ) {
        try {
            providerRepository.ensureSeeded()
            val settings = settingsRepository.settings.value
            val asr = providerRepository.getActive(AiKind.ASR)
                ?: throw AudioCaptureException("尚未启用语音识别服务，请前往「AI 服务」配置")
            val translation = providerRepository.getActive(AiKind.TRANSLATION)
                ?: throw AudioCaptureException("尚未启用翻译服务，请前往「AI 服务」配置")
            if (startGeneration != generation) return

            val acquiredProjection = if (mode == CaptureMode.INTERNAL_AUDIO) {
                acquireProjection(resultCode, resultData)
            } else null
            if (startGeneration != generation) {
                releaseProjection(acquiredProjection)
                return
            }

            val newCapture = RealtimeAudioCapture(applicationContext, mode, acquiredProjection)
            newCapture.start()
            if (startGeneration != generation) {
                newCapture.release()
                releaseProjection(acquiredProjection)
                return
            }
            projection = acquiredProjection
            capture = newCapture
            currentMode = mode
            paused = false
            running = true
            starting = false

            val startElapsed = SystemClock.elapsedRealtime()
            val overlayOk = overlayController.attach(
                initialConfig = settings.overlay,
                render = OverlayRenderState(status = RealtimeStatus.RUNNING),
                reduceMotion = settings.reduceMotion || settings.performanceMode == PerformanceMode.POWER_SAVER,
                powerSaver = settings.performanceMode == PerformanceMode.POWER_SAVER,
            )

            lastLoudElapsedMs = SystemClock.elapsedRealtime()
            RealtimeStateBus.update { state ->
                state.copy(
                    autoPaused = false,
                    translationLatencyMs = null,
                    status = RealtimeStatus.RUNNING,
                    message = if (mode == CaptureMode.INTERNAL_AUDIO) {
                        "正在实时识别内部音频；切换到视频 App 即可看到悬浮字幕"
                    } else {
                        "正在通过麦克风拾取声音，请将手机靠近扬声器"
                    },
                    error = null,
                    sourceLanguage = settings.sourceLanguage,
                    targetLanguage = settings.targetLanguage,
                    asrProviderName = asr.name,
                    translationProviderName = translation.name,
                    asrProviderId = asr.id,
                    translationProviderId = translation.id,
                    captureMode = mode,
                    overlayActive = overlayOk,
                    startedAtElapsedMs = startElapsed,
                    paused = false,
                    latencyMs = null,
                    current = null,
                    history = emptyList(),
                    amplitude = 0f,
                    isSpeaking = false,
                )
            }
            refreshNotification()

            val newPipeline = RealtimePipeline(
                gateway = gateway,
                settings = settings,
                asrProviderId = asr.id,
                translationProviderId = translation.id,
                tempParentDir = cacheDir,
                isLocalAsr = asr.isLocal,
                audioStartElapsedMs = startElapsed,
                onFatalError = { message ->
                    if (startGeneration == generation) mainScope.launch { handleFatalError(message) }
                },
                onPipelineWarning = { warning ->
                    if (startGeneration == generation) {
                        mainScope.launch {
                            RealtimeStateBus.update { it.copy(pipelineWarning = warning) }
                            overlayController.updateRender(RealtimeStateBus.state.value.toOverlayRender())
                        }
                    }
                },
            )
            if (startGeneration != generation) return
            pipeline = newPipeline
            newPipeline.start()
            startExternalMonitorForMode(mode)
            if (BuildConfig.DEBUG) {
                debugChunkInjector = { debugInjectSyntheticChunk() }
            }
            startCaptureLoop(newCapture, newPipeline, mode, startGeneration)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (startGeneration == generation) {
                starting = false
                handleFatalError(friendlyMessage(e))
            }
        }
    }

    private fun acquireProjection(resultCode: Int, resultData: Intent?): MediaProjection {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw AudioCaptureException("当前系统版本不支持内部音频采集")
        }
        if (resultData == null) throw AudioCaptureException("未获得屏幕/音频捕获授权数据")
        val manager = getSystemService(MediaProjectionManager::class.java)
            ?: throw AudioCaptureException("系统未提供 MediaProjectionManager")
        val mediaProjection = try {
            manager.getMediaProjection(resultCode, resultData)
        } catch (e: SecurityException) {
            throw AudioCaptureException("MediaProjection 授权无效或前台服务未就绪：${e.message?.take(80) ?: "权限被拒绝"}")
        } ?: throw AudioCaptureException("MediaProjection 授权失败，请重新开始")
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                mainScope.launch {
                    if (running) {
                        handleFatalError("系统已停止屏幕/音频捕获（可能点击了状态栏的停止共享或锁屏）。实时字幕已结束，可重新开始。")
                    }
                }
            }
        }
        mediaProjection.registerCallback(callback, Handler(Looper.getMainLooper()))
        projectionCallback = callback
        return mediaProjection
    }

    private fun startCaptureLoop(
        audioCapture: RealtimeAudioCapture,
        realtimePipeline: RealtimePipeline,
        mode: CaptureMode,
        loopGeneration: Int,
    ) {
        captureJob?.cancel()
        captureJob = mainScope.launch(Dispatchers.IO) {
            var appliedProfile = RealtimeLatencyProfile.fromName(settingsRepository.settings.value.realtimeLatencyProfile)
            val vad = OnlineVadSegmenter(
                sampleRate = audioCapture.sampleRate,
                endSilenceMs = appliedProfile.endSilenceMs,
                preRollMs = appliedProfile.preRollMs,
                interimIntervalMs = appliedProfile.interimIntervalMs,
                maxSegmentMs = appliedProfile.maxSegmentMs,
            )
            val buffer = ByteArray(1280) // 40 ms of 16 kHz mono PCM16
            var silentMs = 0L
            var silenceWarned = false
            var lastStateAt = 0L
            var lastSilenceCheck = 0L
            try {
                while (isActive) {
                    val wantedProfile = RealtimeLatencyProfile.fromName(settingsRepository.settings.value.realtimeLatencyProfile)
                    if (wantedProfile != appliedProfile) {
                        vad.applyProfile(wantedProfile)
                        appliedProfile = wantedProfile
                    }
                    if (vadResetRequested) {
                        vad.reset(preserveClock = true)
                        vadResetRequested = false
                    }
                    val read = audioCapture.read(buffer)
                    if (read > 0) {
                        if (paused || !running) {
                            silentMs = 0
                            continue
                        }
                        val rmsNow = pcm16Rms(buffer, read)
                        val now = SystemClock.elapsedRealtime()
                        if (rmsNow > 0.0045f) lastLoudElapsedMs = now
                        val chunks = vad.accept(buffer, read)
                        val stamped = if (chunks.isEmpty()) chunks
                            else chunks.map { it.copy(capturedEndElapsedMs = now) }
                        for (chunk in stamped) realtimePipeline.onChunk(chunk)

                        if (now - lastStateAt >= 60L || chunks.isNotEmpty()) {
                            lastStateAt = now
                            val rms = pcm16Rms(buffer, read)
                            RealtimeStateBus.update {
                                it.copy(amplitude = rms.coerceIn(0f, 1f), isSpeaking = vad.isSpeaking)
                            }
                        }

                        // PCM-level silence detection complements capture-policy checks: capturing a
                        // protected/opted-out app succeeds but yields zeros. Warn, never fake subtitles.
                        if (now - lastSilenceCheck >= 40L) {
                            lastSilenceCheck = now
                            val rms = pcm16Rms(buffer, read)
                            val frameMs = read.toLong() * 1000L / (audioCapture.sampleRate * 2L)
                            if (rms > 0.0045f || audioCapture.isSilencedByPolicy()) {
                                if (audioCapture.isSilencedByPolicy()) silentMs += frameMs else silentMs = 0
                                if (silenceWarned && rms > 0.0045f) {
                                    silenceWarned = false
                                    RealtimeStateBus.update { it.copy(captureWarning = null) }
                                }
                            } else {
                                silentMs += frameMs
                                if (silentMs >= SILENCE_WARNING_MS && !silenceWarned && !RealtimeStateBus.state.value.autoPaused) {
                                    silenceWarned = true
                                    RealtimeStateBus.update { it.copy(captureWarning = silenceWarningText(mode)) }
                                }
                            }
                        }
                    } else if (read == AudioRecord.ERROR_INVALID_OPERATION ||
                        read == AudioRecord.ERROR_DEAD_OBJECT ||
                        read == AudioRecord.ERROR_BAD_VALUE
                    ) {
                        throw AudioCaptureException("音频采集中断（错误码 $read），请重新开始")
                    } else {
                        // ERROR_OVERLOAD / transient failure: yield briefly and retry.
                        delay(20L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AudioCaptureException) {
                if (loopGeneration == generation) {
                    mainScope.launch { handleFatalError(e.message ?: "音频采集中断") }
                }
            } catch (e: Exception) {
                if (loopGeneration == generation) {
                    mainScope.launch {
                        handleFatalError("音频采集失败：${redactSecrets(e.message?.take(100) ?: e.javaClass.simpleName)}")
                    }
                }
            }
        }
    }

    private fun silenceWarningText(mode: CaptureMode): String = if (mode == CaptureMode.INTERNAL_AUDIO) {
        "已采集约 ${SILENCE_WARNING_MS / 1000} 秒静音：当前应用可能禁止内部音频采集、受 DRM 保护、视频已暂停或处于静音。请确认媒体正在播放；如仍无声，可结束本次并在实时字幕页切换为「麦克风」模式。"
    } else {
        "已采集约 ${SILENCE_WARNING_MS / 1000} 秒静音：请确认视频正在播放且音量未静音，并让手机靠近扬声器。"
    }

    private fun togglePause() {
        if (!running) return
        setPaused(!paused)
    }

    private fun setPaused(pause: Boolean) {
        if (!running || (paused == pause && !RealtimeStateBus.state.value.autoPaused)) return
        paused = pause
        vadResetRequested = true
        externalMonitor?.manualReset()
        pipeline?.setPaused(pause)
        RealtimeStateBus.update { state ->
            state.copy(
                paused = pause,
                autoPaused = false,
                status = if (pause) RealtimeStatus.PAUSED else RealtimeStatus.RUNNING,
                message = if (pause) "已暂停识别，在途与排队请求已停止" else "已恢复实时识别",
                isSpeaking = false,
                amplitude = 0f,
            )
        }
        if (pause) {
            RealtimeStateBus.update { it.copy(captureWarning = null) }
        }
        refreshNotification()
        overlayController.updateRender(RealtimeStateBus.state.value.toOverlayRender())
    }

    private fun startExternalMonitorForMode(mode: CaptureMode) {
        externalMonitor?.stop()
        val internalMode = mode == CaptureMode.INTERNAL_AUDIO
        externalMonitor = ExternalPlaybackMonitor(
            context = this,
            scope = mainScope,
            stateMachine = ExternalPauseStateMachine(internalAudioMode = internalMode),
            enabledProvider = { running && !starting && lastSettings.autoPauseOnExternalSilence },
            manualPausedProvider = { paused || !running },
            loudProvider = { SystemClock.elapsedRealtime() - lastLoudElapsedMs <= 250L },
            onAutoPauseChange = { autoPause -> setExternalAutoPaused(autoPause) },
        )
        externalMonitor?.start()
    }

    private fun setExternalAutoPaused(autoPause: Boolean) {
        if (!running || paused) return
        if (autoPause) {
            vadResetRequested = true
            pipeline?.setPaused(true)
            RealtimeStateBus.update { state ->
                state.copy(
                    autoPaused = true,
                    captureWarning = null,
                    isSpeaking = false,
                    amplitude = 0f,
                    message = "外部播放已暂停，已停止请求以节省额度（恢复播放自动继续）",
                )
            }
        } else {
            vadResetRequested = true
            lastLoudElapsedMs = SystemClock.elapsedRealtime()
            pipeline?.setPaused(false)
            RealtimeStateBus.update { state ->
                state.copy(
                    autoPaused = false,
                    captureWarning = null,
                    status = RealtimeStatus.RUNNING,
                    paused = false,
                    message = "已检测到播放恢复，继续实时字幕",
                )
            }
        }
        refreshNotification()
        overlayController.updateRender(RealtimeStateBus.state.value.toOverlayRender())
    }

    private fun handleFatalError(message: String) {
        val wasActive = running || starting
        running = false
        starting = false
        paused = false
        cleanupCaptureAndPipeline()
        if (wasActive) {
            RealtimeStateBus.update { state ->
                state.copy(
                    status = RealtimeStatus.ERROR,
                    error = message,
                    message = "实时字幕已停止",
                    paused = false,
                    isSpeaking = false,
                    amplitude = 0f,
                )
            }
            overlayController.updateRender(RealtimeStateBus.state.value.toOverlayRender())
            refreshNotification()
            val errorGeneration = generation
            stopJob?.cancel()
            if (overlayController.canDrawOverlay() && RealtimeStateBus.state.value.overlayActive) {
                // Keep the error on the overlay briefly, then release window/service.
                stopJob = mainScope.launch {
                    delay(3200L)
                    if (errorGeneration == generation) {
                        overlayController.detach()
                        isForeground = false
                        runCatching { ServiceCompat.stopForeground(this@RealtimeCaptionService, ServiceCompat.STOP_FOREGROUND_REMOVE) }
                        stopSelf()
                    }
                }
            } else {
                isForeground = false
                runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
                stopSelf()
            }
        }
    }

    private fun forceCleanup() {
        running = false
        starting = false
        paused = false
        debugChunkInjector = null
        cleanupCaptureAndPipeline()
        overlayController.detach()
    }

    /** Debug-build-only: injects a synthetic finalized speech chunk into the live pipeline. */
    private fun debugInjectSyntheticChunk() {
        if (!BuildConfig.DEBUG) return
        val activePipeline = pipeline ?: return
        if (!running || paused) return
        val state = RealtimeStateBus.state.value
        val elapsed = (SystemClock.elapsedRealtime() - state.startedAtElapsedMs).coerceAtLeast(1_500L)
        val endMs = elapsed
        val startMs = (endMs - 1_500L).coerceAtLeast(0L)
        val durationMs = (endMs - startMs).coerceAtLeast(800L)
        val pcm = ByteArray((durationMs * WavUtils.SAMPLE_RATE / 1000L * 2L).toInt())
        val sequence = debugSequence++
        activePipeline.onChunk(
            SpeechChunk(
                segmentId = sequence,
                startMs = startMs,
                endMs = endMs,
                pcm = pcm,
                isFinal = true,
                reason = FinalReason.FLUSH,
                capturedEndElapsedMs = SystemClock.elapsedRealtime() - 1_200L,
            )
        )
    }

    private fun cleanupCaptureAndPipeline() {
        externalMonitor?.stop()
        captureJob?.cancel()
        captureJob = null
        pipeline?.stop()
        pipeline = null
        capture?.release()
        capture = null
        releaseProjection(projection)
        projection = null
    }

    private fun releaseProjection(activeProjection: MediaProjection?) {
        val callback = projectionCallback
        projectionCallback = null
        if (activeProjection != null) {
            if (callback != null) runCatching { activeProjection.unregisterCallback(callback) }
            runCatching { activeProjection.stop() }
        }
    }

    private fun refreshNotification() {
        if (!isForeground) return
        runCatching {
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager?.notify(
                NotificationHelper.REALTIME_NOTIFICATION_ID,
                NotificationHelper.realtimeNotification(this, RealtimeStateBus.state.value),
            )
        }
    }

    private fun friendlyMessage(e: Throwable): String = when (e) {
        is AudioCaptureException -> e.message ?: "音频采集启动失败"
        else -> "启动实时字幕失败：${redactSecrets(e.message ?: e.javaClass.simpleName)}"
    }

    private fun RealtimeUiState.toOverlayRender(): OverlayRenderState = OverlayRenderState(
        status = status,
        source = current?.source.orEmpty(),
        translation = current?.translation.orEmpty(),
        paused = paused || status == RealtimeStatus.PAUSED || autoPaused,
        autoPaused = autoPaused,
        warning = when {
            autoPaused -> "外部播放已暂停，已停止请求（恢复播放自动继续）"
            else -> pipelineWarning ?: captureWarning
        },
        error = error,
        latencyMs = latencyMs,
        amplitude = amplitude,
        isSpeaking = isSpeaking,
    )

    companion object {
        const val ACTION_START = "com.lumina.captions.action.START_REALTIME"
        const val ACTION_STOP = "com.lumina.captions.action.STOP_REALTIME"
        const val ACTION_TOGGLE_PAUSE = "com.lumina.captions.action.TOGGLE_PAUSE_REALTIME"
        const val ACTION_PAUSE = "com.lumina.captions.action.PAUSE_REALTIME"
        const val ACTION_RESUME = "com.lumina.captions.action.RESUME_REALTIME"
        const val EXTRA_MODE = "capture_mode"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val SILENCE_WARNING_MS = 8_500L

        /** Set only in debug builds; invoked by the debug-only broadcast test harness. */
        @Volatile
        var debugChunkInjector: (() -> Unit)? = null
        private var debugSequence = 500L

        fun startIntent(
            context: Context,
            mode: CaptureMode,
            resultCode: Int = 0,
            resultData: Intent? = null,
        ): Intent = Intent(context, RealtimeCaptionService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_MODE, mode.name)
            putExtra(EXTRA_RESULT_CODE, resultCode)
            if (resultData != null) putExtra(EXTRA_RESULT_DATA, resultData)
        }

        fun sendCommand(context: Context, action: String) {
            runCatching {
                context.startService(Intent(context, RealtimeCaptionService::class.java).setAction(action))
            }
        }

        fun stop(context: Context) = sendCommand(context, ACTION_STOP)

        fun togglePause(context: Context) = sendCommand(context, ACTION_TOGGLE_PAUSE)

        /** Android 14+ prefers whole-display projection config; audio capture mixes all eligible apps. */
        fun createScreenCaptureIntent(context: Context): Intent {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                manager.createScreenCaptureIntent()
            }
        }
    }
}
