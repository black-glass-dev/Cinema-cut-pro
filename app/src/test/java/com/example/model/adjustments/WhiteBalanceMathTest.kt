package com.example.model.adjustments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhiteBalanceMathTest {
    @Test fun savedMathVersionsRemainStableUntilExplicitOptIn() {
        val legacyV1 = VideoAdjustmentParams(colorMathVersion = 1)
        val priorV2 = VideoAdjustmentParams(colorMathVersion = 2)
        assertEquals(1, legacyV1.colorMathVersion)
        assertEquals(2, priorV2.colorMathVersion)
        assertEquals(3, legacyV1.optIntoCurrentColorMath().colorMathVersion)
        assertEquals(3, priorV2.optIntoCurrentColorMath().colorMathVersion)
        assertEquals(3, VideoAdjustmentParams.default().colorMathVersion)
    }

    @Test fun legacyVersionRetainsHistoricalFormula() {
        val gains = WhiteBalanceMath.gains(.5f, .5f, 1)
        assertEquals(1.1f, gains.red, .00001f)
        assertEquals(1.1f, gains.green, .00001f)
        assertEquals(1f, gains.blue, .00001f)
    }

    @Test fun legacyNegativeTintRetainsHistoricalRedGain() {
        val gains = WhiteBalanceMath.gains(0f, -.5f, 1)
        assertEquals(1.1f, gains.red, .00001f)
        assertEquals(1f, gains.green, .00001f)
        assertEquals(1f, gains.blue, .00001f)
    }

    @Test fun versionTwoTemperatureAndTintMoveInExpectedDirectionsWithoutLumaDrift() {
        val warm = WhiteBalanceMath.gains(.5f, 0f, 2)
        assertTrue("positive temperature should warm (R > B)", warm.red > warm.blue)
        val greenTint = WhiteBalanceMath.gains(0f, .5f, 2)
        assertTrue("positive tint should move toward green", greenTint.green > greenTint.red && greenTint.green > greenTint.blue)
        val magentaTint = WhiteBalanceMath.gains(0f, -.5f, 2)
        assertTrue("negative tint should move away from green", magentaTint.red > magentaTint.green && magentaTint.blue > magentaTint.green)
        listOf(warm, greenTint, magentaTint).forEach { gains ->
            val neutralLuma = .2126f * gains.red + .7152f * gains.green + .0722f * gains.blue
            assertEquals("white-balance chroma shift should preserve Rec.709 luma", 1f, neutralLuma, .00001f)
        }
    }

    @Test fun encodedSrgbCpuReferenceUsesTransferDecodeAndEncode() {
        val gray = WhiteBalanceMath.applyEncodedSrgb(.5f, .5f, .5f, .5f, .5f)
        assertEquals(.494488f, gray.red, .00002f)
        assertEquals(.503914f, gray.green, .00002f)
        assertEquals(.476464f, gray.blue, .00002f)

        val color = WhiteBalanceMath.applyEncodedSrgb(.8f, .4f, .2f, .5f, .5f)
        assertEquals(.791508f, color.red, .00002f)
        assertEquals(.403209f, color.green, .00002f)
        assertEquals(.189186f, color.blue, .00002f)
    }

    @Test fun encodedSrgbWhiteBalanceThenExposureMatchesLinearLightReference() {
        val wb = WhiteBalanceMath.applyEncodedSrgb(.3f, .2f, .1f, .5f, .5f)
        val cpuResult = WhiteBalanceMath.applyEncodedSrgbExposure(wb.red, wb.green, wb.blue, 1f)
        assertEquals("CPU output remains encoded sRGB", .414162f, cpuResult.red, .0002f)
        assertEquals("CPU output remains encoded sRGB", .287785f, cpuResult.green, .0002f)
        assertEquals("CPU output remains encoded sRGB", .143126f, cpuResult.blue, .0002f)

        fun decode(v: Float) = if (v <= .04045f) v / 12.92f else Math.pow(((v + .055f) / 1.055f).toDouble(), 2.4).toFloat()
        // The production shader consumes linear working values; compare after decoding the CPU's
        // explicitly encoded-sRGB output into that same declared linear domain.
        assertEquals(.143010f, decode(cpuResult.red), .001f)
        assertEquals(.067336f, decode(cpuResult.green), .001f)
        assertEquals(.018066f, decode(cpuResult.blue), .001f)
    }

    @Test fun boundariesAndCombinedSettingsStayFiniteAndPositive() {
        for (temperature in listOf(-1f, -.5f, 0f, .5f, 1f)) for (tint in listOf(-1f, 0f, 1f)) {
            val gains = WhiteBalanceMath.gains(temperature, tint, 2)
            listOf(gains.red, gains.green, gains.blue).forEach {
                assertTrue(it.isFinite() && it in 0.8f..1.25f)
            }
        }
    }
}
