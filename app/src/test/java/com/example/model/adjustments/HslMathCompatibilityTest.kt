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
        assertEquals(1, decoded.colorMathVersion)
        assertEquals("None", decoded.inputLogType)
    }

    @Test fun adjustmentLayerMergeKeepsTargetCompatibilityVersion() {
        val modernBase = AdjustmentStack("base-modern", TargetType.CLIP, "clip", params = VideoAdjustmentParams.default())
        val modernOverlay = AdjustmentStack("layer-modern", TargetType.ADJUSTMENT_LAYER, "layer", params = VideoAdjustmentParams.default().copy(exposureStops = 1f))
        val modernMerged = modernBase.mergeWithAdjustmentLayer(modernOverlay)
        assertEquals(2, modernMerged.hslMathVersion)
        assertEquals(3, modernMerged.colorMathVersion)

        val legacyBase = AdjustmentStack("base-legacy", TargetType.CLIP, "clip", params = VideoAdjustmentParams())
        val newOverlay = AdjustmentStack("layer-new", TargetType.ADJUSTMENT_LAYER, "layer", params = VideoAdjustmentParams.default().copy(exposureStops = 1f))
        val legacyMerged = legacyBase.mergeWithAdjustmentLayer(newOverlay)
        assertEquals(1, legacyMerged.hslMathVersion)
        assertEquals(1, legacyMerged.colorMathVersion)
    }

    @Test fun newlyCreatedGradesUseTrueHslAndRoundTripVersion() {
        val fresh = VideoAdjustmentParams.default()
        assertEquals(2, fresh.hslMathVersion)
        assertEquals(3, fresh.colorMathVersion)
        val roundTrip = Json.decodeFromString<VideoAdjustmentParams>(Json.encodeToString(fresh))
        assertEquals(2, roundTrip.hslMathVersion)
        assertEquals(3, roundTrip.colorMathVersion)

        val v2Project = VideoAdjustmentParams(colorMathVersion = 2)
        val restoredV2 = Json.decodeFromString<VideoAdjustmentParams>(Json.encodeToString(v2Project))
        assertEquals(2, restoredV2.colorMathVersion)
        assertEquals(3, restoredV2.optIntoCurrentColorMath().colorMathVersion)
        assertEquals(2, restoredV2.optIntoCurrentColorMath().copy(colorMathVersion = restoredV2.colorMathVersion).colorMathVersion)
    }
}
