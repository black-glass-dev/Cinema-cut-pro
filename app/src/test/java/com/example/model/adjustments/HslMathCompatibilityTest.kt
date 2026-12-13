package com.example.model.adjustments

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class HslMathCompatibilityTest {
    @Test fun constructorAndOldSerializedPayloadKeepLegacyHslVersion() {
        assertEquals(1, VideoAdjustmentParams().hslMathVersion)
        val decoded = Json.decodeFromString<VideoAdjustmentParams>("{}")
        assertEquals(1, decoded.hslMathVersion)
        assertEquals("None", decoded.inputLogType)
    }

    @Test fun newlyCreatedGradesUseTrueHslAndRoundTripVersion() {
        val fresh = VideoAdjustmentParams.default()
        assertEquals(2, fresh.hslMathVersion)
        assertEquals(2, Json.decodeFromString<VideoAdjustmentParams>(Json.encodeToString(fresh)).hslMathVersion)
    }
}
