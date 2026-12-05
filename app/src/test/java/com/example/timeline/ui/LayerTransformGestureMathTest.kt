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
    fun fitBoundsMatchSquarePortraitAndLandscapeMediaInsideTheProjectFrame() {
        assertEquals(1080f to 1080f, LayerTransformGestureMath.fitContentSize(1920f, 1080f, 1f))
        assertEquals(607.5f to 1080f, LayerTransformGestureMath.fitContentSize(1920f, 1080f, 9f / 16f))
        assertEquals(1920f to 1080f, LayerTransformGestureMath.fitContentSize(1920f, 1080f, 16f / 9f))
    }

    @Test
    fun handleHitTargetsTrackTheVisibleScaleOfSmallAndLargeLayers() {
        assertEquals(
            20f,
            LayerTransformGestureMath.screenDistanceForHitTest(1_000f, 0f, 0.1f, 0.1f, 0.2f),
            0.001f
        )
        assertEquals(
            200f,
            LayerTransformGestureMath.screenDistanceForHitTest(1_000f, 0f, 1f, 1f, 0.2f),
            0.001f
        )
    }

    @Test
    fun cornerResizeRespondsSmoothlyInBothDirectionsAndPreservesAUsableMinimum() {
        val startX = 500f
        val startY = 300f
        val outward = LayerTransformGestureMath.proportionalScaleFactor(
            startX, startY, 700f, 500f, 1f, 1f, 500f, 300f
        )
        val inward = LayerTransformGestureMath.proportionalScaleFactor(
            startX, startY, 250f, 150f, 1f, 1f, 500f, 300f
        )
        val minimum = LayerTransformGestureMath.proportionalScaleFactor(
            startX, startY, -100_000f, -100_000f, 1f, 1f, 500f, 300f
        )
        assertEquals(1.5f, outward, 0.0001f)
        assertEquals(0.5f, inward, 0.0001f)
        assertEquals(0.03f, minimum, 0.0001f)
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
