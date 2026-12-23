package com.lumina.captions.realtime

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RealtimeStateBusTest {
    @Before fun setUp() {
        RealtimeStateBus.resetIdle()
        RealtimeStateBus.update { it.copy(status = RealtimeStatus.RUNNING) }
    }

    @After fun tearDown() {
        RealtimeStateBus.resetIdle()
    }

    @Test fun sourceFinalIsPublishedImmediatelyAndTranslationUpdatesInPlace() {
        RealtimeStateBus.publishFinalSource(sequence = 1001L, source = "こんにちは", latencyMs = 840L)
        var state = RealtimeStateBus.state.value
        assertEquals("こんにちは", state.current?.source)
        assertEquals("", state.current?.translation)
        assertEquals(1, state.finalizedCount)
        assertEquals(1, state.history.size)
        assertEquals(840L, state.history.single().latencyMs)

        RealtimeStateBus.publishFinalTranslation(sequence = 1001L, translation = "你好")
        state = RealtimeStateBus.state.value
        assertEquals("你好", state.current?.translation)
        assertEquals("こんにちは", state.history.single().source)
        assertEquals("你好", state.history.single().translation)
        assertEquals(1, state.history.size)
        assertEquals(1, state.finalizedCount)
    }

    @Test fun lateTranslationDoesNotOverwriteNewerInterimButUpdatesHistory() {
        RealtimeStateBus.publishFinalSource(sequence = 1001L, source = "Line one", latencyMs = 700L)
        RealtimeStateBus.publishInterim(sequence = 2000L, segmentId = 2L, source = "Next line", translation = null)
        RealtimeStateBus.publishFinalTranslation(sequence = 1001L, translation = "第一句")

        val state = RealtimeStateBus.state.value
        assertEquals(2000L, state.current?.sequence)
        assertTrue(state.current?.isFinal == false)
        val finalItem = state.history.first { it.sequence == 1001L }
        assertEquals("第一句", finalItem.translation)
        assertEquals(1, state.finalizedCount)
    }

    @Test fun translationFailureIsAttachedToExistingFinalSource() {
        RealtimeStateBus.publishFinalSource(sequence = 3001L, source = "Hello", latencyMs = 500L)
        RealtimeStateBus.publishFinalTranslation(sequence = 3001L, translation = "", translationError = "翻译超时")

        val state = RealtimeStateBus.state.value
        assertEquals("Hello", state.current?.source)
        assertEquals("翻译超时", state.current?.translationError)
        assertEquals("翻译超时", state.history.single().translationError)
    }
}
