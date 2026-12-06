package com.example.model.adjustments

import com.example.model.colorgrade.CurveParams
import com.example.model.colorgrade.CurvePoint
import org.junit.Assert.assertEquals
import org.junit.Test

class AdjustmentStackCurveBlendTest {
    @Test
    fun gammaControlIsCenteredAndAdjustmentMergePreservesBaseParameters() {
        val base = AdjustmentStack(
            stackId = "base",
            targetType = TargetType.CLIP,
            targetId = "clip",
            params = VideoAdjustmentParams.default().copy(
                temperature = 0.25f,
                sharpness = 0.2f
            )
        )
        val layerParams = AdjustmentStack("gamma-editor", TargetType.CLIP, "clip")
            .updateParam("gamma", 1f).params.copy(temperature = 0.1f)
        val layer = AdjustmentStack(
            stackId = "layer",
            targetType = TargetType.ADJUSTMENT_LAYER,
            targetId = "layer",
            params = layerParams,
            opacity = 0.5f
        )

        val merged = base.mergeWithAdjustmentLayer(layer)

        assertEquals(0.30f, merged.temperature, 0.0001f)
        assertEquals(0.2f, merged.sharpness, 0.0001f)
        assertEquals(1.5f, merged.gamma.x, 0.0001f)
        assertEquals(1.5f, merged.gamma.y, 0.0001f)
        assertEquals(1.5f, merged.gamma.z, 0.0001f)
        assertEquals(1f, AdjustmentStack("reset", TargetType.CLIP, "clip").resetParam("gamma").params.gamma.x, 0.0001f)
    }

    @Test
    fun mergingAdjustmentLayerBlendsAndPreservesCurveData() {
        val base = AdjustmentStack(
            stackId = "base",
            targetType = TargetType.CLIP,
            targetId = "clip"
        )
        val overlayCurves = CurveParams().copy(
            masterPoints = listOf(CurvePoint(0f, 0.4f), CurvePoint(1f, 0.6f))
        )
        val overlay = AdjustmentStack(
            stackId = "overlay",
            targetType = TargetType.CLIP,
            targetId = "clip",
            params = VideoAdjustmentParams.default().copy(curves = overlayCurves),
            opacity = 0.5f
        )

        val merged = base.mergeWithAdjustmentLayer(overlay)

        assertEquals(0.2f, merged.curves.masterPoints.first().y, 0.0001f)
        assertEquals(0.8f, merged.curves.masterPoints.last().y, 0.0001f)
    }
}
