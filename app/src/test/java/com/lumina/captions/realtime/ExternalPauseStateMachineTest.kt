package com.lumina.captions.realtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPauseStateMachineTest {
    @Test fun internalAudioPausesWhenPlayerInactiveWithoutSound() {
        val sm = ExternalPauseStateMachine(internalAudioMode = true)
        assertNull(sm.onSample(0L, true, false, systemMediaPlaying = true, loudNow = true))
        // Player goes to paused (not in active playback configurations) + silence.
        assertNull(sm.onSample(1000L, true, false, systemMediaPlaying = false, loudNow = false))
        assertNull(sm.onSample(2150L, true, false, systemMediaPlaying = false, loudNow = false))
        assertTrue(sm.onSample(2300L, true, false, systemMediaPlaying = false, loudNow = false)!!)
        assertTrue(sm.autoPaused)
    }

    @Test fun pureSilenceTriggersFallbackEvenWhenPlayerConfigStillActive() {
        val sm = ExternalPauseStateMachine(internalAudioMode = true)
        assertNull(sm.onSample(100L, true, false, systemMediaPlaying = true, loudNow = false))
        assertNull(sm.onSample(1500L, true, false, systemMediaPlaying = true, loudNow = false))
        assertTrue(sm.onSample(1601L, true, false, systemMediaPlaying = true, loudNow = false)!!)
        assertTrue(sm.autoPaused)
    }

    @Test fun resumesAutomaticallyOnLoudSoundOrActivePlayer() {
        val sm = ExternalPauseStateMachine(internalAudioMode = true, loudResumeMs = 200L)
        sm.onSample(0L, true, false, false, false)
        assertTrue(sm.onSample(1600L, true, false, false, false)!!)

        // Short click under 200ms does not resume.
        assertNull(sm.onSample(1700L, true, false, false, loudNow = true))
        assertNull(sm.onSample(1760L, true, false, false, loudNow = false))
        assertTrue(sm.autoPaused)

        // System media playing resumes immediately.
        assertFalse(sm.onSample(1800L, true, false, systemMediaPlaying = true, loudNow = false)!!)
        assertFalse(sm.autoPaused)
    }

    @Test fun loudSustainedSoundResumesWithoutPlayerCallback() {
        val sm = ExternalPauseStateMachine(internalAudioMode = true, loudResumeMs = 200L)
        sm.onSample(0L, true, false, false, false)
        sm.onSample(1600L, true, false, false, false)
        assertNull(sm.onSample(2000L, true, false, false, loudNow = true))
        assertFalse(sm.onSample(2200L, true, false, false, loudNow = true)!!)
        assertFalse(sm.autoPaused)
    }

    @Test fun disabledOrManualPausedNeverAutoPauses() {
        val sm = ExternalPauseStateMachine(internalAudioMode = true)
        for (t in 0L..5_000L step 500L) {
            assertNull(sm.onSample(t, enabled = false, manualPaused = false, systemMediaPlaying = false, loudNow = false))
            assertNull(sm.onSample(t, enabled = true, manualPaused = true, systemMediaPlaying = false, loudNow = false))
        }
        assertFalse(sm.autoPaused)
        // Re-enable: timer restarted fresh, so still not paused immediately at t=5000.
        assertNull(sm.onSample(5000L, enabled = true, manualPaused = false, systemMediaPlaying = false, loudNow = false))
        assertFalse(sm.autoPaused)
    }

    @Test fun microphoneModeUsesSilenceOnlyAndPlayerFalseIgnored() {
        val sm = ExternalPauseStateMachine(internalAudioMode = false)
        assertNull(sm.onSample(0L, true, false, systemMediaPlaying = false, loudNow = true))
        // Even though systemMediaPlaying=false, mic mode only pauses on silence >= silenceTriggerMs (1500).
        assertNull(sm.onSample(1200L, true, false, systemMediaPlaying = false, loudNow = true))
    }
}
