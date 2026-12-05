package com.example.timeline.ui

import com.example.timeline.ui.viewport.LayerTransformGestureMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerTransformGestureMathTest {
    @Test
    fun mapsViewMovementBackToProjectPixelsForConsistentPositioning() {
        val fitScale = LayerTransformGestureMath.fitScale(640f, 360f, 3840f, 2160f)
        assertEquals(1f / 6f, fitScale, 0.0001f)
        assertEquals(600f, LayerTransformGestureMath.projectDelta(100f, fitScale), 0.001f)
        assertEquals(100f, 600f * fitScale, 0.001f)
    }

    @Test
    fun cornerDragOutwardEnlargesAndDraggingInwardShrinksProportionally() {
        val outward = LayerTransformGestureMath.scaleFactor(
            deltaXProject = 500f,
            deltaYProject = 400f,
            cornerX = 1f,
            cornerY = 1f,
            projectWidth = 3840f,
            projectHeight = 2160f
        )
        val inward = LayerTransformGestureMath.scaleFactor(
            deltaXProject = -500f,
            deltaYProject = -400f,
            cornerX = 1f,
            cornerY = 1f,
            projectWidth = 3840f,
            projectHeight = 2160f
        )
        assertTrue("dragging outward should enlarge", outward > 1f)
        assertTrue("dragging inward should shrink", inward < 1f)
        assertEquals(1f, outward * inward, 0.0001f)
    }
}
