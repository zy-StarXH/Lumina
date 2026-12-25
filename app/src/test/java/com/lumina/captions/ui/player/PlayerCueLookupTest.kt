package com.lumina.captions.ui.player

import com.lumina.captions.domain.model.SubtitleCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerCueLookupTest {
    private val cues = listOf(
        SubtitleCue(id = 1, taskId = 1, index = 0, startMs = 1000, endMs = 3000, text = "A"),
        SubtitleCue(id = 2, taskId = 1, index = 1, startMs = 3200, endMs = 6000, text = "B"),
        SubtitleCue(id = 3, taskId = 1, index = 2, startMs = 5500, endMs = 8000, text = "C"),
    ).sortedBy { it.startMs }

    @Test fun boundaryStartInclusiveEndExclusive() {
        assertNull(PlayerCueLookup.findInSorted(cues, 999L))
        assertEquals("A", PlayerCueLookup.findInSorted(cues, 1000L)?.text)
        assertEquals("A", PlayerCueLookup.findInSorted(cues, 2999L)?.text)
        assertEquals("B", PlayerCueLookup.findInSorted(cues, 3200L)?.text)
        assertNull(PlayerCueLookup.findInSorted(cues, 3100L))
    }

    @Test fun overlappingCuesPreferLatestStarted() {
        assertEquals("C", PlayerCueLookup.findInSorted(cues, 5600L)?.text)
        assertEquals("B", PlayerCueLookup.findInSorted(cues, 5400L)?.text)
        assertEquals("C", PlayerCueLookup.findInSorted(cues, 6100L)?.text)
    }

    @Test fun positiveOffsetDelaysSubtitleAppearance() {
        // +500ms offset: cue A appears at 1500..3500 instead of 1000..3000
        assertNull(PlayerCueLookup.findInSorted(cues, 1200L, offsetMs = 500L))
        assertEquals("A", PlayerCueLookup.findInSorted(cues, 1600L, offsetMs = 500L)?.text)
        assertEquals("A", PlayerCueLookup.findInSorted(cues, 3300L, offsetMs = 500L)?.text)
    }

    @Test fun negativeOffsetAdvancesSubtitleAppearance() {
        // -500ms offset: cue A appears at 500..2500
        assertEquals("A", PlayerCueLookup.findInSorted(cues, 600L, offsetMs = -500L)?.text)
        assertNull(PlayerCueLookup.findInSorted(cues, 200L, offsetMs = -500L))
    }

    @Test fun unsortedInputHandledByPublicApiAndZeroDurationCueVisible() {
        val shuffled = listOf(cues[2], cues[0], cues[1])
        assertEquals("A", PlayerCueLookup.findActive(shuffled, 1500L)?.text)
        val pointCue = listOf(SubtitleCue(taskId = 1, index = 0, startMs = 2000, endMs = 2000, text = "P"))
        assertEquals("P", PlayerCueLookup.findInSorted(pointCue, 2000L)?.text)
        assertNull(PlayerCueLookup.findInSorted(pointCue, 2001L))
    }

    @Test fun offsetLabelsAreHumanReadable() {
        assertEquals("未偏移（0 秒）", PlayerCueLookup.formatOffset(0))
        assertEquals("延后 1.5 秒", PlayerCueLookup.formatOffset(1500))
        assertEquals("提前 0.5 秒", PlayerCueLookup.formatOffset(-500))
        assertEquals("-0.5s", PlayerCueLookup.shortOffsetLabel(-500))
    }
}
