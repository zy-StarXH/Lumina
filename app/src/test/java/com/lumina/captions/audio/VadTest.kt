package com.lumina.captions.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class VadTest {
    private val sampleRate = 16_000

    private fun silence(durationMs: Int): ByteArray =
        ByteArray(sampleRate * 2 * durationMs / 1000)

    private fun tone(durationMs: Int, amplitude: Double = 0.35, freq: Double = 440.0): ByteArray {
        val samples = sampleRate * durationMs / 1000
        val buffer = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until samples) {
            val value = (sin(2.0 * PI * freq * i / sampleRate) * amplitude * 32767.0).toInt()
                .coerceIn(-32768, 32767)
            buffer.putShort(value.toShort())
        }
        return buffer.array()
    }

    private fun feed(vad: OnlineVadSegmenter, pcm: ByteArray, chunkSize: Int = 1280): List<SpeechChunk> {
        val events = mutableListOf<SpeechChunk>()
        var offset = 0
        while (offset < pcm.size) {
            val len = minOf(chunkSize, pcm.size - offset)
            val slice = pcm.copyOfRange(offset, offset + len)
            events += vad.accept(slice, len)
            offset += len
        }
        return events
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArray(parts.sumOf { it.size })
        var pos = 0
        parts.forEach { System.arraycopy(it, 0, out, pos, it.size); pos += it.size }
        return out
    }

    @Test fun pureSilenceProducesNoEvents() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        val events = feed(vad, silence(1500))
        assertTrue(events.isEmpty())
        assertEquals(null, vad.flush())
        assertEquals(false, vad.isSpeaking)
    }

    @Test fun speechEmitsInterimThenSilenceFinal() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        val events = feed(vad, concat(silence(400), tone(2600), silence(900)))
        val interims = events.filter { !it.isFinal }
        val finals = events.filter { it.isFinal }
        assertEquals(1, finals.size)
        val final = finals.first()
        assertEquals(FinalReason.SILENCE, final.reason)
        assertTrue("pre-roll should start before speech onset, got ${final.startMs}", final.startMs in 150..400)
        assertTrue("final should include speech and end at stream end: ${final.endMs}", final.endMs in 3000..3950)
        assertTrue("duration ${final.durationMs} should cover speech", final.durationMs >= 2700)
        assertEquals(final.durationMs, WavUtils.pcmDurationMs(final.pcm.size))
        assertTrue(interims.isNotEmpty())
        val lastInterim = interims.last()
        assertEquals(final.segmentId, lastInterim.segmentId)
        assertTrue(lastInterim.pcm.size <= final.pcm.size)
        assertTrue(lastInterim.durationMs < final.durationMs)
        // All audio of the segment from pre-roll start onward is preserved.
        assertEquals(final.pcm.size, final.pcm.size / 2 * 2)
    }

    @Test fun shortClickIsDiscarded() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        val events = feed(vad, concat(silence(200), tone(100), silence(900)))
        assertTrue(events.none { it.isFinal })
    }

    @Test fun longContinuousSpeechSplitsAtMaxLengthAndFlushFinalizesTail() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        val events = feed(vad, concat(silence(100), tone(12_000)), chunkSize = 1280).toMutableList()
        val firstFinal = events.firstOrNull { it.isFinal }
        assertNotNull(firstFinal)
        assertEquals(FinalReason.MAX_LENGTH, firstFinal!!.reason)
        assertTrue("max length segment should be < 10s, got ${firstFinal.durationMs}", firstFinal.durationMs in 9_300..9_650)
        val tail = vad.flush()
        assertNotNull(tail)
        assertEquals(FinalReason.FLUSH, tail!!.reason)
        assertTrue(tail.segmentId > firstFinal.segmentId)
        assertTrue(tail.durationMs > 1_500)
        assertEquals(false, vad.isSpeaking)
    }

    @Test fun flushFinalizesSpeechWithoutTrailingSilence() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        val events = feed(vad, tone(900))
        assertTrue(events.none { it.isFinal })
        val tail = vad.flush()
        assertNotNull(tail)
        assertEquals(FinalReason.FLUSH, tail!!.reason)
        assertTrue(tail.durationMs >= 880)
        assertEquals(1L, tail.segmentId)
        assertEquals(null, vad.flush())
    }

    @Test fun amplitudeIsNormalizedRms() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        feed(vad, tone(300, amplitude = 0.35), chunkSize = 640)
        // RMS of a 0.35 amplitude sine is 0.35/sqrt(2) ~= 0.2475.
        assertTrue("unexpected amplitude ${vad.lastAmplitude}", vad.lastAmplitude in 0.20f..0.30f)
        assertTrue(vad.isSpeaking)
    }

    @Test fun toneAtLowAmplitudeDoesNotTrigger() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        val events = feed(vad, concat(tone(1000, amplitude = 0.002), silence(500)))
        assertTrue(events.isEmpty())
        assertEquals(null, vad.flush())
    }

    @Test fun outputIndependentOfInputChunking() {
        val stream = concat(silence(300), tone(2200), silence(800), tone(1800), silence(900))
        val a = OnlineVadSegmenter(sampleRate = sampleRate)
        val eventsA = feed(a, stream, chunkSize = 256)
        val b = OnlineVadSegmenter(sampleRate = sampleRate)
        val eventsB = feed(b, stream, chunkSize = 1280)
        val finalsA = eventsA.filter { it.isFinal }
        val finalsB = eventsB.filter { it.isFinal }
        assertEquals(2, finalsA.size)
        assertEquals(finalsA.map { it.segmentId to it.durationMs }, finalsB.map { it.segmentId to it.durationMs })
        assertTrue(finalsA.all { it.reason == FinalReason.SILENCE })
    }

    @Test fun resetClearsStateAndIds() {
        val vad = OnlineVadSegmenter(sampleRate = sampleRate)
        feed(vad, concat(tone(500), silence(800)))
        assertTrue(vad.segmentsStarted >= 1)
        vad.reset()
        assertEquals(0L, vad.segmentsStarted)
        assertEquals(false, vad.isSpeaking)
        assertEquals(null, vad.flush())
        val events = feed(vad, concat(tone(500), silence(800)))
        assertTrue(events.any { it.isFinal && it.segmentId == 1L })
    }
}
