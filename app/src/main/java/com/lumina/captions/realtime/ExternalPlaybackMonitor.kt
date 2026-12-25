package com.lumina.captions.realtime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pure Kotlin state machine deciding when external playback has paused/resumed so the realtime
 * pipeline stops spending model quota and resumes automatically.
 *
 * Inputs (sampled periodically):
 *  - [systemMediaPlaying]: whether AudioManager reports at least one active USAGE_MEDIA/GAME/UNKNOWN
 *    playback configuration (AOSP only lists players in PLAYER_STATE_STARTED). Null when signal is
 *    not used (e.g. microphone mode or query unavailable).
 *  - [loudNow]: whether the current PCM window exceeds the loudness threshold.
 */
class ExternalPauseStateMachine(
    val internalAudioMode: Boolean = true,
    val silenceTriggerMs: Long = 1_500L,
    val playerStoppedTriggerMs: Long = 1_200L,
    val loudResumeMs: Long = 200L,
) {
    var autoPaused: Boolean = false
        private set

    private var silenceSinceMs: Long? = null
    private var playerInactiveSinceMs: Long? = null
    private var loudSinceMs: Long? = null

    fun resetTimer() {
        silenceSinceMs = null
        playerInactiveSinceMs = null
        loudSinceMs = null
    }

    /**
     * Returns an action to take, or null when nothing changed.
     * Only transitions state when [enabled] is true (except clearing stale timers).
     */
    fun onSample(
        nowMs: Long,
        enabled: Boolean,
        manualPaused: Boolean,
        systemMediaPlaying: Boolean?,
        loudNow: Boolean,
    ): Boolean? {
        if (!enabled || manualPaused) {
            resetTimer()
            return null
        }
        if (loudNow) {
            silenceSinceMs = null
            if (loudSinceMs == null) loudSinceMs = nowMs
        } else {
            loudSinceMs = null
            if (silenceSinceMs == null) silenceSinceMs = nowMs
        }

        val silentFor = silenceSinceMs?.let { nowMs - it } ?: 0L
        if (systemMediaPlaying == false || !internalAudioMode) {
            if (systemMediaPlaying == false) {
                if (playerInactiveSinceMs == null) playerInactiveSinceMs = nowMs
            } else {
                playerInactiveSinceMs = null
            }
        } else {
            playerInactiveSinceMs = null
        }
        val playerStoppedFor = playerInactiveSinceMs?.let { nowMs - it } ?: 0L

        if (!autoPaused) {
            val shouldPause = silentFor >= silenceTriggerMs ||
                (internalAudioMode && systemMediaPlaying == false && playerStoppedFor >= playerStoppedTriggerMs && !loudNow)
            if (shouldPause) {
                autoPaused = true
                resetTimer()
                return true
            }
        } else {
            val loudEnough = loudNow && (loudSinceMs?.let { nowMs - it } ?: 0L) >= loudResumeMs
            val playerResumed = internalAudioMode && systemMediaPlaying == true
            if (loudEnough || playerResumed) {
                autoPaused = false
                resetTimer()
                return false
            }
        }
        return null
    }
}

/**
 * Observes active audio playback configurations of other apps via public API 26+ AudioManager APIs.
 * Note: `getActivePlaybackConfigurations()` only returns players currently in PLAYER_STATE_STARTED;
 * paused players drop out of the list. It cannot identify a single target package in mixed audio,
 * so it is paired with PCM silence detection in [ExternalPauseStateMachine].
 */
class SystemMediaPlaybackWatcher(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var systemMediaPlaying: Boolean? = null
        private set

    private var callbackRegistered = false
    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            refresh()
        }
    }

    fun start() {
        if (callbackRegistered) return
        runCatching {
            audioManager?.registerAudioPlaybackCallback(callback, mainHandler)
            callbackRegistered = true
        }
        refresh()
    }

    fun stop() {
        if (callbackRegistered) {
            runCatching { audioManager?.unregisterAudioPlaybackCallback(callback) }
            callbackRegistered = false
        }
        systemMediaPlaying = null
    }

    fun refresh() {
        systemMediaPlaying = runCatching {
            val list = audioManager?.activePlaybackConfigurations ?: return@runCatching null
            list.any { cfg ->
                val usage = cfg.audioAttributes?.usage
                usage == AudioAttributes.USAGE_MEDIA ||
                    usage == AudioAttributes.USAGE_GAME ||
                    usage == AudioAttributes.USAGE_UNKNOWN
            }
        }.getOrNull()
    }
}

/** Coordinator combining system playback watcher with a periodic sampler loop. */
class ExternalPlaybackMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val stateMachine: ExternalPauseStateMachine,
    private val enabledProvider: () -> Boolean,
    private val manualPausedProvider: () -> Boolean,
    private val loudProvider: () -> Boolean,
    private val onAutoPauseChange: (Boolean) -> Unit,
) {
    private val watcher = SystemMediaPlaybackWatcher(context, scope)
    private var pollJob: Job? = null

    fun start() {
        watcher.start()
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                watcher.refresh()
                val action = stateMachine.onSample(
                    nowMs = android.os.SystemClock.elapsedRealtime(),
                    enabled = enabledProvider(),
                    manualPaused = manualPausedProvider(),
                    systemMediaPlaying = watcher.systemMediaPlaying,
                    loudNow = loudProvider(),
                )
                if (action != null) onAutoPauseChange(action)
                delay(200L)
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        watcher.stop()
    }

    fun manualReset() {
        stateMachine.resetTimer()
    }

    val autoPaused: Boolean get() = stateMachine.autoPaused
}
