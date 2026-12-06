package com.example.timeline.export.backend

import com.example.timeline.core.Rational
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Media3PresentationTimeMappingTest {
    @Test
    fun mapsTrimmedSourcePtsToNonZeroTimelineStart() {
        val fps = Rational(30, 1)
        assertEquals(900L, sourcePresentationTimeToTimelineFrame(5_000_000L, 150L, 900L, fps))
        assertEquals(915L, sourcePresentationTimeToTimelineFrame(5_500_000L, 150L, 900L, fps))
    }

    @Test
    fun rejectsFramesBeforeTheClipTrimAndInvalidTimestamps() {
        val fps = Rational(30, 1)
        assertNull(sourcePresentationTimeToTimelineFrame(4_966_666L, 150L, 900L, fps))
        assertNull(sourcePresentationTimeToTimelineFrame(-1L, 150L, 900L, fps))
    }
}
