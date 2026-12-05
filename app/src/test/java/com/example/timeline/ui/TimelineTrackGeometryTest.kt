package com.example.timeline.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTrackGeometryTest {
    @Test
    fun rowOffsetsAccumulateVariableMainAndLayerHeights() {
        val rows = listOf(64f, 40f, 40f)

        assertEquals(0f, TimelineTrackGeometry.rowTopPx(rows, 0, 6f), 0.001f)
        assertEquals(70f, TimelineTrackGeometry.rowTopPx(rows, 1, 6f), 0.001f)
        assertEquals(116f, TimelineTrackGeometry.rowTopPx(rows, 2, 6f), 0.001f)
        assertEquals(162f, TimelineTrackGeometry.totalHeightPx(rows, 6f), 0.001f)
    }
}
