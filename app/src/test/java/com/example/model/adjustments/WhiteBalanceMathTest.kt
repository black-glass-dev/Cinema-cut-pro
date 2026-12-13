package com.example.model.adjustments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhiteBalanceMathTest {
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

    @Test fun boundariesAndCombinedSettingsStayFiniteAndPositive() {
        for (temperature in listOf(-1f, -.5f, 0f, .5f, 1f)) for (tint in listOf(-1f, 0f, 1f)) {
            val gains = WhiteBalanceMath.gains(temperature, tint, 2)
            listOf(gains.red, gains.green, gains.blue).forEach {
                assertTrue(it.isFinite() && it in 0.8f..1.25f)
            }
        }
    }
}
