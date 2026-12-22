package com.lumina.captions.audio

import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.sqrt

/**
 * One speech segment emitted by [OnlineVadSegmenter].
 * Interim chunks carry the full audio accumulated so far for the same segment; the final chunk
 * replaces the interim result. [segmentId] increases monotonically so stale results can be dropped.
 */
data class SpeechChunk(
    val segmentId: Long,
    val startMs: Long,
    val endMs: Long,
    val pcm: ByteArray,
    val isFinal: Boolean,
    val reason: FinalReason? = null,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

enum class FinalReason { SILENCE, MAX_LENGTH, FLUSH }

/**
 * Lightweight adaptive-energy voice activity detector with:
 *  - 20 ms frames and adaptive noise floor (hysteresis on start/stop)
 *  - pre-roll so the first syllable is preserved
 *  - dynamic interim chunks for low-latency streaming ASR
 *  - finalization on trailing silence or a hard max length
 *
 * Pure Kotlin and deterministic, so it is covered by JVM unit tests.
 * Energy VAD is intentionally simple and robust for clean playback audio; it does not claim
 * speaker separation or music/lyrics classification.
 */
class OnlineVadSegmenter(
    private val sampleRate: Int = 16_000,
    private val frameMs: Int = 20,
    private val preRollMs: Int = 280,
    private val endSilenceMs: Int = 620,
    private val minSpeechMs: Int = 220,
    private val interimIntervalMs: Long = 1_700L,
    private val maxSegmentMs: Long = 9_500L,
    private val absoluteThreshold: Float = 0.012f,
    private val noiseMultiplier: Float = 3.2f,
) {
    init {
        require(sampleRate % 1000 == 0 || (sampleRate * frameMs) % 1000 == 0)
        require(frameMs > 0 && preRollMs >= 0 && endSilenceMs > 0 && maxSegmentMs > minSpeechMs)
    }

    private val frameSamples = sampleRate * frameMs / 1000
    private val frameBytes = frameSamples * 2
    private val preRollFrames = preRollMs / frameMs
    private val endSilenceFrames = (endSilenceMs + frameMs - 1) / frameMs
    private val startFramesRequired = 2

    private val frameAccumulator = ByteArray(frameBytes)
    private var accumulatorSize = 0

    private val preRoll = ArrayDeque<ByteArray>()
    private var loudFrameCount = 0
    private var frameIndex = 0L
    private var nextSegmentId = 1L

    private var speaking = false
    private var segmentStartMs = 0L
    private var segmentEndMs = 0L
    private var quietFrames = 0
    private var speechFrames = 0
    private var nextInterimAtMs = 0L
    private val segmentBuffer = ByteArrayOutputStream()

    var noiseFloor: Float = 0.004f
        private set
    var lastAmplitude: Float = 0f
        private set
    val isSpeaking: Boolean get() = speaking
    val segmentsStarted: Long get() = nextSegmentId - 1L

    private fun threshold(): Float = max(absoluteThreshold, noiseFloor * noiseMultiplier)

    /** Feeds arbitrary-sized PCM16 little-endian mono bytes and returns zero or more chunks. */
    fun accept(pcm: ByteArray, length: Int = pcm.size): List<SpeechChunk> {
        val chunks = ArrayList<SpeechChunk>(1)
        var offset = 0
        while (offset < length) {
            val copy = minOf(frameBytes - accumulatorSize, length - offset)
            System.arraycopy(pcm, offset, frameAccumulator, accumulatorSize, copy)
            accumulatorSize += copy
            offset += copy
            if (accumulatorSize == frameBytes) {
                accumulatorSize = 0
                processFrame(frameAccumulator)?.let { chunks += it }
            }
        }
        return chunks
    }

    private fun processFrame(frame: ByteArray): SpeechChunk? {
        frameIndex++
        val rms = rmsNormalized(frame)
        lastAmplitude = rms
        val currentlyLoud = rms > threshold()
        var emitted: SpeechChunk? = null

        if (!speaking) {
            if (preRollFrames > 0) {
                preRoll.addLast(frame.copyOf())
                while (preRoll.size > preRollFrames) preRoll.removeFirst()
            }
            // Adapt noise floor only while quiet, with fast adaptation for sudden silence.
            noiseFloor = noiseFloor * 0.985f + rms * 0.015f
            if (currentlyLoud) {
                loudFrameCount++
                if (loudFrameCount >= startFramesRequired) {
                    startSegment()
                }
            } else {
                loudFrameCount = 0
            }
            return null
        }

        segmentBuffer.write(frame)
        segmentEndMs = frameIndex * frameMs
        if (currentlyLoud) {
            quietFrames = 0
            speechFrames++
        } else {
            quietFrames++
        }
        val segmentDuration = segmentEndMs - segmentStartMs

        if (quietFrames >= endSilenceFrames) {
            emitted = finalizeSegment(FinalReason.SILENCE)
        } else if (segmentDuration >= maxSegmentMs) {
            emitted = finalizeSegment(FinalReason.MAX_LENGTH)
        } else if (segmentDuration >= nextInterimAtMs) {
            val bytes = segmentBuffer.toByteArray()
            emitted = SpeechChunk(
                segmentId = nextSegmentId,
                startMs = segmentStartMs,
                endMs = segmentEndMs,
                pcm = bytes,
                isFinal = false,
            )
            nextInterimAtMs += interimIntervalMs
        }
        return emitted
    }

    private fun startSegment() {
        speaking = true
        segmentBuffer.reset()
        preRoll.forEach { segmentBuffer.write(it) }
        val framesInSegment = preRoll.size + (loudFrameCount - 1)
        // Current frame is already in preRoll (it was appended above), so segment starts at
        // frameIndex - preRoll.size frames.
        val startFrame = (frameIndex - preRoll.size).coerceAtLeast(0L)
        segmentStartMs = startFrame * frameMs
        segmentEndMs = frameIndex * frameMs
        preRoll.clear()
        quietFrames = 0
        speechFrames = startFramesRequired
        nextInterimAtMs = interimIntervalMs
        loudFrameCount = 0
        if (framesInSegment < 0) segmentStartMs = segmentEndMs
    }

    private fun finalizeSegment(reason: FinalReason): SpeechChunk? {
        val duration = segmentEndMs - segmentStartMs
        val pcm = segmentBuffer.toByteArray()
        // Require enough actual loud frames, not just pre-roll/silence padding, so short clicks
        // or keyboard taps never trigger a paid ASR request.
        val speechMs = speechFrames.toLong() * frameMs
        val chunk = if (speechMs >= minSpeechMs && pcm.isNotEmpty()) {
            SpeechChunk(
                segmentId = nextSegmentId,
                startMs = segmentStartMs,
                endMs = segmentEndMs,
                pcm = pcm,
                isFinal = true,
                reason = reason,
            )
        } else {
            null
        }
        nextSegmentId++
        speaking = false
        segmentBuffer.reset()
        quietFrames = 0
        speechFrames = 0
        loudFrameCount = 0
        preRoll.clear()
        return chunk
    }

    /** Finalizes any in-progress speech at end-of-stream. */
    fun flush(): SpeechChunk? {
        if (!speaking) {
            preRoll.clear()
            return null
        }
        // Extend tail to the current frame boundary if partial bytes remain (less than one frame).
        if (accumulatorSize > 0) {
            segmentBuffer.write(frameAccumulator, 0, accumulatorSize)
            accumulatorSize = 0
        }
        return finalizeSegment(FinalReason.FLUSH)
    }

    fun reset() {
        accumulatorSize = 0
        preRoll.clear()
        loudFrameCount = 0
        frameIndex = 0L
        nextSegmentId = 1L
        speaking = false
        segmentStartMs = 0L
        segmentEndMs = 0L
        quietFrames = 0
        speechFrames = 0
        segmentBuffer.reset()
        noiseFloor = 0.004f
        lastAmplitude = 0f
    }

    private fun rmsNormalized(frame: ByteArray): Float {
        var sum = 0.0
        var i = 0
        while (i < frame.size) {
            val lo = frame[i].toInt() and 0xFF
            val hi = frame[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sum += sample.toDouble() * sample.toDouble()
            i += 2
        }
        val rms = sqrt(sum / (frame.size / 2).coerceAtLeast(1)) / 32768.0
        return rms.toFloat()
    }
}

/** Utility for tests and UI meters to compute normalized RMS of a PCM16 buffer. */
fun pcm16Rms(pcm: ByteArray, length: Int = pcm.size): Float {
    if (length < 2) return 0f
    var sum = 0.0
    var i = 0
    val end = length - 1
    while (i < end) {
        val lo = pcm[i].toInt() and 0xFF
        val hi = pcm[i + 1].toInt()
        val sample = (hi shl 8) or lo
        sum += sample.toDouble() * sample.toDouble()
        i += 2
    }
    return (sqrt(sum / (length / 2).coerceAtLeast(1)) / 32768.0).toFloat()
}
