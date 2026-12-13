package com.example.model.adjustments

import kotlin.math.pow

/** White balance response helpers. V1/V2 persisted behavior is retained; V3 opts CPU bitmap exposure into linear light. */
object WhiteBalanceMath {
    data class Gains(val red: Float, val green: Float, val blue: Float)

    fun v2Gains(temperature: Float, tint: Float): Gains = gains(temperature, tint, 2)

    /** Apply v2 gains to an encoded full-range sRGB/Rec.709 RGB pixel and return encoded RGB. */
    fun applyEncodedSrgb(red: Float, green: Float, blue: Float, temperature: Float, tint: Float): Gains {
        fun decode(value: Float): Float = if (value <= 0.04045f) value / 12.92f
            else ((value + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        fun encode(value: Float): Float = if (value <= 0.0031308f) value * 12.92f
            else (1.055 * value.coerceAtLeast(0f).toDouble().pow(1.0 / 2.4) - 0.055).toFloat()
        val gains = v2Gains(temperature, tint)
        return Gains(
            encode(decode(red.coerceIn(0f, 1f)) * gains.red).coerceIn(0f, 1f),
            encode(decode(green.coerceIn(0f, 1f)) * gains.green).coerceIn(0f, 1f),
            encode(decode(blue.coerceIn(0f, 1f)) * gains.blue).coerceIn(0f, 1f)
        )
    }

    /** Apply linear-light exposure to an encoded sRGB pixel, returning encoded sRGB. */
    fun applyEncodedSrgbExposure(red: Float, green: Float, blue: Float, exposureStops: Float): Gains {
        fun decode(value: Float): Float = if (value <= 0.04045f) value / 12.92f
            else ((value + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
        fun encode(value: Float): Float = if (value <= 0.0031308f) value * 12.92f
            else (1.055 * value.coerceAtLeast(0f).toDouble().pow(1.0 / 2.4) - 0.055).toFloat()
        val exposure = 2.0.pow(exposureStops.toDouble()).toFloat()
        return Gains(
            encode(decode(red.coerceIn(0f, 1f)) * exposure).coerceIn(0f, 1f),
            encode(decode(green.coerceIn(0f, 1f)) * exposure).coerceIn(0f, 1f),
            encode(decode(blue.coerceIn(0f, 1f)) * exposure).coerceIn(0f, 1f)
        )
    }

    fun gains(temperature: Float, tint: Float, version: Int): Gains {
        val t = temperature.coerceIn(-1f, 1f)
        val g = tint.coerceIn(-1f, 1f)
        if (version <= 1) {
            val tempR = if (t > 0f) 1f + t * 0.2f else 1f
            val tempB = if (t < 0f) 1f - t * 0.2f else 1f
            val tintG = if (g > 0f) 1f + g * 0.2f else 1f
            val tintR = if (g < 0f) 1f - g * 0.2f else 1f
            return Gains(tempR * tintR, tintG, tempB)
        }
        // Gentle warm/cool and green/magenta chromatic gain axes. Normalize weighted luma so a
        // neutral patch does not brighten/darken simply because the white point is being shifted.
        val r = (1f + 0.08f * t) * (1f - 0.08f * g)
        val green = 1f * (1f + 0.08f * g)
        val b = (1f - 0.08f * t) * (1f - 0.08f * g)
        val y = (0.2126f * r + 0.7152f * green + 0.0722f * b).coerceAtLeast(0.0001f)
        return Gains(r / y, green / y, b / y)
    }
}
