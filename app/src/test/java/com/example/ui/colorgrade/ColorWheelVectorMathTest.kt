package com.example.ui.colorgrade

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorWheelVectorMathTest {
    @Test fun hueRingCardinalsMapToDisplayedRgbHues() {
        val red = ColorWheelVectorMath.fromPosition(1f, 0f)
        assertTrue(red.r > 0f && red.g < 0f && red.b < 0f)
        val green = ColorWheelVectorMath.fromPosition(0f, 1f)
        assertEquals(0f, green.r, .0001f)
        assertTrue(green.g > 0f && green.b < 0f)
        val cyan = ColorWheelVectorMath.fromPosition(-1f, 0f)
        assertTrue(cyan.r < 0f && cyan.g > 0f && cyan.b > 0f)
        val magenta = ColorWheelVectorMath.fromPosition(0f, -1f)
        assertEquals(0f, magenta.r, .0001f)
        assertTrue(magenta.g < 0f && magenta.b > 0f)
    }

    @Test fun wheelCenterIsNeutralAndRadialSensitivityIsBounded() {
        val center = ColorWheelVectorMath.fromPosition(0f, 0f)
        assertEquals(0f, center.r, 0f)
        assertEquals(0f, center.g, 0f)
        assertEquals(0f, center.b, 0f)
        val half = ColorWheelVectorMath.fromPosition(.5f, 0f)
        val edge = ColorWheelVectorMath.fromPosition(1f, 0f)
        assertTrue(kotlin.math.abs(half.r) < kotlin.math.abs(edge.r))
        assertTrue(listOf(edge.r, edge.g, edge.b).all { it.isFinite() && kotlin.math.abs(it) <= .35f })
        assertEquals(ColorWheelVectorMath.fromPosition(Float.NaN, 0f), center)
    }
}
