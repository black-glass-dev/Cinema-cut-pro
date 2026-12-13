package com.example.ui.colorgrade

import com.example.model.colorgrade.ColorWheelParams
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.sqrt

/** Maps a screen-clockwise HSV hue-ring position to RGB wheel deltas. */
object ColorWheelVectorMath {
    fun fromPosition(x: Float, y: Float, strength: Float = 0.35f): ColorWheelParams {
        if (!x.isFinite() || !y.isFinite() || !strength.isFinite()) return ColorWheelParams()
        val radius = sqrt(x * x + y * y).coerceAtMost(1f)
        if (radius < 0.0001f) return ColorWheelParams()
        val hue = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0).toFloat()
        val sector = hue / 60f
        val chroma = 1f
        val secondary = chroma * (1f - kotlin.math.abs(sector % 2f - 1f))
        val rgb = when (floor(sector).toInt().coerceIn(0, 5)) {
            0 -> floatArrayOf(chroma, secondary, 0f)
            1 -> floatArrayOf(secondary, chroma, 0f)
            2 -> floatArrayOf(0f, chroma, secondary)
            3 -> floatArrayOf(0f, secondary, chroma)
            4 -> floatArrayOf(secondary, 0f, chroma)
            else -> floatArrayOf(chroma, 0f, secondary)
        }
        val mean = (rgb[0] + rgb[1] + rgb[2]) / 3f
        val scale = strength.coerceIn(0f, 1f) * radius * radius
        return ColorWheelParams(
            r = ((rgb[0] - mean) * scale).coerceIn(-0.35f, 0.35f),
            g = ((rgb[1] - mean) * scale).coerceIn(-0.35f, 0.35f),
            b = ((rgb[2] - mean) * scale).coerceIn(-0.35f, 0.35f)
        )
    }
}
