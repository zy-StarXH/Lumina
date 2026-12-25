package com.lumina.captions.ui.player

import com.lumina.captions.domain.model.SubtitleCue
import java.util.Locale

/**
 * Pure Kotlin cue lookup with subtitle time-offset support.
 * For an on-screen position, a cue is visible when `positionMs` falls inside
 * `[cue.startMs + offsetMs, cue.endMs + offsetMs)` (positive offset = subtitles appear later).
 */
object PlayerCueLookup {

    fun findActive(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long = 0L): SubtitleCue? {
        if (cues.isEmpty()) return null
        val sorted = if (cues.zipWithNext().all { (a, b) -> a.startMs <= b.startMs }) cues
            else cues.sortedBy { it.startMs }
        return findInSorted(sorted, positionMs, offsetMs)
    }

    /**
     * Binary search on start timestamps sorted ascending, then walk backwards over
     * overlapping candidates (bounded) and pick the latest-starting active cue.
     */
    fun findInSorted(sortedCues: List<SubtitleCue>, positionMs: Long, offsetMs: Long = 0L): SubtitleCue? {
        if (sortedCues.isEmpty() || positionMs < 0L) return null
        // Upper bound: first index with startMs + offsetMs > positionMs.
        var low = 0
        var high = sortedCues.size
        while (low < high) {
            val mid = (low + high) ushr 1
            val start = sortedCues[mid].startMs + offsetMs
            if (start > positionMs) high = mid else low = mid + 1
        }
        var i = low - 1
        val minIndex = (i - 64).coerceAtLeast(0)
        var best: SubtitleCue? = null
        var bestStart = Long.MIN_VALUE
        while (i >= minIndex) {
            val cue = sortedCues[i]
            val start = cue.startMs + offsetMs
            val end = (cue.endMs + offsetMs).coerceAtLeast(start + 1L)
            if (positionMs in start until end && start >= bestStart) {
                best = cue
                bestStart = start
            }
            i--
        }
        return best
    }

    fun formatOffset(offsetMs: Long): String {
        val absMs = kotlin.math.abs(offsetMs)
        val text = String.format(Locale.US, "%.1f", absMs / 1000.0).removeSuffix(".0")
        return when {
            offsetMs > 0 -> "延后 ${text} 秒"
            offsetMs < 0 -> "提前 ${text} 秒"
            else -> "未偏移（0 秒）"
        }
    }

    fun shortOffsetLabel(offsetMs: Long): String {
        val text = String.format(Locale.US, "%.1f", kotlin.math.abs(offsetMs) / 1000.0).removeSuffix(".0")
        return when {
            offsetMs > 0 -> "+${text}s"
            offsetMs < 0 -> "-${text}s"
            else -> "0s"
        }
    }
}
