package com.lumina.captions.realtime

import com.lumina.captions.audio.FinalReason
import com.lumina.captions.audio.SpeechChunk
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.translate.TranslatedItem
import com.lumina.captions.provider.translate.TranslationRequest
import com.lumina.captions.provider.translate.TranslationResult
import com.lumina.captions.provider.translate.TokenUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class RealtimePipelineTest {
    private lateinit var tempRoot: File

    @Before fun setUp() {
        RealtimeStateBus.resetIdle()
        RealtimeStateBus.update { it.copy(status = RealtimeStatus.RUNNING) }
        tempRoot = File(System.getProperty("java.io.tmpdir"), "lumina_rt_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After fun tearDown() {
        RealtimeStateBus.resetIdle()
        tempRoot.deleteRecursively()
    }

    private fun finalChunk(id: Long, endMs: Long = id * 2000L): SpeechChunk = SpeechChunk(
        segmentId = id,
        startMs = endMs - 1200L,
        endMs = endMs,
        pcm = ByteArray(32_000),
        isFinal = true,
        reason = FinalReason.SILENCE,
        capturedEndElapsedMs = System.currentTimeMillis() - 1200L,
    )

    @Test fun slowTranslationDoesNotBlockLaterAsrAndPatchesCorrectEntries() = runBlocking {
        val asrOrder = Collections.synchronizedList(mutableListOf<Long>())
        val pipeline = RealtimePipeline(
            settings = AppSettings(sourceLanguage = "en", targetLanguage = "zh"),
            asrProviderId = 1L,
            translationProviderId = 2L,
            tempParentDir = tempRoot,
            audioStartElapsedMs = System.currentTimeMillis(),
            onFatalError = { throw AssertionError("unexpected fatal: $it") },
            onPipelineWarning = {},
            clock = { System.currentTimeMillis() },
            transcribeFn = { req: AsrRequest, _, _ ->
                asrOrder.add(req.sequence.toLong())
                AsrResult(segments = listOf(AsrSegment(0L, req.durationMs, "seg_${req.sequence}")))
            },
            translateFn = { req: TranslationRequest, _, _ ->
                val text = req.items.first().text
                // First segment's translation takes much longer than second segment's ASR+MT.
                if (text == "seg_1") delay(900L) else delay(50L)
                TranslationResult(
                    items = listOf(TranslatedItem(1, "译_$text")),
                    usage = TokenUsage(10, 5),
                )
            },
        )
        pipeline.start()
        pipeline.onChunk(finalChunk(1L))
        pipeline.onChunk(finalChunk(2L))
        // Give parallel ASR for segment 2 a chance while segment 1 MT is still sleeping.
        delay(400L)
        assertTrue("seg_2 ASR must have run before seg_1 MT finishes, ran: $asrOrder", asrOrder.contains(2L))
        delay(1200L)
        val state = RealtimeStateBus.state.value
        assertEquals(2, state.history.size)
        assertEquals("译_seg_1", state.history.first { it.source == "seg_1" }.translation)
        assertEquals("译_seg_2", state.history.first { it.source == "seg_2" }.translation)
        assertEquals(2, state.finalizedCount)
        pipeline.stop()
    }

    @Test fun preTranslatedInterimIsReusedForFinalWithoutSecondMtCall() = runBlocking {
        val mtCalls = AtomicInteger(0)
        val pipeline = RealtimePipeline(
            settings = AppSettings(sourceLanguage = "en", targetLanguage = "zh"),
            asrProviderId = 1L,
            translationProviderId = 2L,
            tempParentDir = tempRoot,
            audioStartElapsedMs = System.currentTimeMillis(),
            onFatalError = {},
            onPipelineWarning = {},
            clock = { System.currentTimeMillis() },
            transcribeFn = { req, _, _ ->
                // Both interim and final recognize the exact same sentence.
                AsrResult(segments = listOf(AsrSegment(0L, req.durationMs, "Hello world.")))
            },
            translateFn = { req, _, _ ->
                mtCalls.incrementAndGet()
                TranslationResult(
                    items = listOf(TranslatedItem(1, "你好世界")),
                    usage = TokenUsage(5, 3),
                )
            },
        )
        pipeline.start()
        pipeline.onChunk(
            SpeechChunk(segmentId = 1L, startMs = 0L, endMs = 1200L, pcm = ByteArray(1000), isFinal = false)
        )
        delay(400L)
        pipeline.onChunk(finalChunk(1L))
        delay(600L)
        assertEquals("Pre-translated text matching final must reuse cached MT result", 1, mtCalls.get())
        val item = RealtimeStateBus.state.value.history.single()
        assertEquals("Hello world.", item.source)
        assertEquals("你好世界", item.translation)
        pipeline.stop()
    }

    @Test fun manualPauseCancelsInFlightRequestsAndDropsLateEpochResults() = runBlocking {
        val started = AtomicInteger(0)
        val cancelled = AtomicInteger(0)
        val pipeline = RealtimePipeline(
            settings = AppSettings(sourceLanguage = "en", targetLanguage = "zh"),
            asrProviderId = 1L,
            translationProviderId = 2L,
            tempParentDir = tempRoot,
            audioStartElapsedMs = System.currentTimeMillis(),
            onFatalError = {},
            onPipelineWarning = {},
            clock = { System.currentTimeMillis() },
            transcribeFn = { req, _, _ ->
                started.incrementAndGet()
                try {
                    // Non-cooperative slow native-like work: ignores coroutine cancellation briefly.
                    val deadline = System.currentTimeMillis() + 500L
                    while (System.currentTimeMillis() < deadline) {
                        delay(30L)
                    }
                    AsrResult(segments = listOf(AsrSegment(0L, req.durationMs, "late_$started")))
                } catch (e: CancellationException) {
                    cancelled.incrementAndGet()
                    throw e
                }
            },
            translateFn = { req, _, _ ->
                TranslationResult(items = listOf(TranslatedItem(1, "不应出现")), usage = TokenUsage(1, 1))
            },
        )
        pipeline.start()
        pipeline.onChunk(finalChunk(1L))
        val waitDeadline = System.currentTimeMillis() + 2_000L
        while (started.get() == 0 && System.currentTimeMillis() < waitDeadline) delay(10L)
        delay(40L)
        pipeline.setPaused(true)
        delay(50L)
        assertEquals(1, cancelled.get())
        delay(700L)
        val state = RealtimeStateBus.state.value
        assertTrue("Paused epoch must not publish results, got ${state.history}", state.history.isEmpty())

        // Resume and emit a new segment: fresh epoch processes normally.
        pipeline.setPaused(false)
        pipeline.onChunk(finalChunk(5L))
        delay(900L)
        val resumed = RealtimeStateBus.state.value
        assertEquals(1, resumed.history.size)
        assertTrue(resumed.history.single().sequence >= 5000L)
        pipeline.stop()
    }

    @Test fun nonCooperativeNativeDecodeResultIsDiscardedAfterPauseEpochChange() = runBlocking {
        val pipeline = RealtimePipeline(
            settings = AppSettings(sourceLanguage = "en", targetLanguage = "zh"),
            asrProviderId = 1L,
            translationProviderId = 2L,
            tempParentDir = tempRoot,
            audioStartElapsedMs = System.currentTimeMillis(),
            onFatalError = {},
            onPipelineWarning = {},
            clock = { System.currentTimeMillis() },
            transcribeFn = { req, _, _ ->
                // Simulate non-interruptible native decode via NonCancellable-like delay loop.
                val until = System.currentTimeMillis() + 350L
                while (System.currentTimeMillis() < until) {
                    try {
                        delay(20L)
                    } catch (ce: CancellationException) {
                        // Ignore cancellation like native decode does; keep running until done.
                    }
                }
                AsrResult(segments = listOf(AsrSegment(0L, req.durationMs, "stale_text")))
            },
            translateFn = { _, _, _ -> error("must not translate stale result") },
        )
        pipeline.start()
        pipeline.onChunk(finalChunk(1L))
        delay(60L)
        pipeline.setPaused(true)
        delay(600L)
        assertTrue(RealtimeStateBus.state.value.history.isEmpty())
        pipeline.stop()
    }
}
