package com.example.timeline.engine.preview

import com.example.timeline.core.Rational
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectPlaybackClockTest {
    @Test
    fun advancesAtProjectFrameRateWithoutDependingOnDecoderCallbacks() {
        assertEquals(24L, ProjectPlaybackClock.frameAt(0L, 1_000L, Rational(24, 1)))
        assertEquals(180L, ProjectPlaybackClock.frameAt(120L, 2_500L, Rational(24, 1)))
    }

    @Test
    fun supportsFractionalFrameRatesAndKeepsTheStartOnInvalidElapsedTime() {
        assertEquals(48L, ProjectPlaybackClock.frameAt(0L, 2_002L, Rational(24_000, 1_001)))
        assertEquals(15L, ProjectPlaybackClock.frameAt(15L, -1L, Rational(30, 1)))
    }

    @Test
    fun saturatesRatherThanWrappingOnVeryLongPlayback() {
        assertEquals(Long.MAX_VALUE, ProjectPlaybackClock.frameAt(Long.MAX_VALUE - 1L, Long.MAX_VALUE, Rational(60, 1)))
    }
}
