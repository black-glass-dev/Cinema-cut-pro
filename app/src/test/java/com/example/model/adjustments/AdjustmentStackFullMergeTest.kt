package com.example.model.adjustments

import com.example.model.colorgrade.CurveParams
import com.example.model.colorgrade.CurvePoint
import com.example.model.adjustments.engine.ToneMappingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class AdjustmentStackFullMergeTest {
    @Test
    fun fullOpacityLayerRetainsEveryPersistedParameterField() {
        val overlay = VideoAdjustmentParams.default().copy(
            exposureStops = 0.2f,
            brightness = 0.21f,
            contrast = 0.22f,
            highlights = 0.23f,
            shadows = 0.24f,
            whites = 0.25f,
            blacks = 0.26f,
            fade = 0.27f,
            saturation = 1.28f,
            vibrance = 0.29f,
            temperature = 0.3f,
            temperatureKelvin = 5200f,
            tint = 0.31f,
            sharpness = 0.32f,
            clarity = 0.33f,
            structure = 0.34f,
            dehaze = 0.35f,
            grainAmount = 0.36f,
            grainSize = 0.37f,
            grainRoughness = 0.38f,
            vignetteAmount = 0.39f,
            vignetteMidpoint = 0.4f,
            vignetteFeather = 0.41f,
            vignetteRoundness = 0.42f,
            lift = Vector3(0.1f, 0.2f, 0.3f),
            gamma = Vector3(1.1f, 1.2f, 1.3f),
            gain = Vector3(1.4f, 1.5f, 1.6f),
            offsetWheel = Vector3(0.03f, 0.04f, 0.05f),
            skinToneProtection = 0.43f,
            skinToneShowMask = true,
            skinToneHueCenter = 0.44f,
            skinToneHueWidth = 0.045f,
            shadowColorBalance = Vector3(0.1f, 0.2f, 0.3f),
            midtoneColorBalance = Vector3(0.2f, 0.3f, 0.4f),
            highlightColorBalance = Vector3(0.3f, 0.4f, 0.5f),
            shadowLumaRange = floatArrayOf(0.02f, 0.31f),
            midtoneLumaRange = floatArrayOf(0.32f, 0.67f),
            highlightLumaRange = floatArrayOf(0.68f, 0.98f),
            inputLogType = "S-Log3",
            hslHue = FloatArray(8) { 0.01f * (it + 1) },
            hslSat = FloatArray(8) { 0.02f * (it + 1) },
            hslLum = FloatArray(8) { 0.03f * (it + 1) },
            curves = CurveParams().copy(masterPoints = listOf(CurvePoint(0f, 0.1f), CurvePoint(1f, 0.9f))),
            lutId = "test-lut",
            lutIntensity = 0.45f,
            inputLogProfile = LogProfile.SLOG3,
            inputColorSpace = ColorSpaceProfile.REC_2020,
            outputColorSpace = ColorSpaceProfile.SRGB,
            toneMappingMode = ToneMappingMode.FILMIC,
            highlightRolloff = 0.46f,
            qualEnabled = true,
            qualHueCenter = 0.47f,
            qualHueWidth = 0.11f,
            qualHueFeather = 0.06f,
            qualSatMin = 0.08f,
            qualSatMax = 0.92f,
            qualSatFeather = 0.12f,
            qualLumMin = 0.09f,
            qualLumMax = 0.91f,
            qualLumFeather = 0.13f,
            qualInvert = true,
            qualShowMatte = true,
            qualHueShift = 0.14f,
            qualSat = 1.15f,
            qualLum = 0.16f,
            qualContrast = 0.17f,
            qualTemp = 0.18f,
            qualTint = 0.19f,
            redChannelMultiplier = 1.2f,
            greenChannelMultiplier = 1.3f,
            blueChannelMultiplier = 1.4f,
            redOffset = 0.2f,
            greenOffset = 0.3f,
            blueOffset = 0.4f,
            rgbChannelMixer = floatArrayOf(0.8f, 0.1f, 0.1f, 0.1f, 0.8f, 0.1f, 0.1f, 0.1f, 0.8f)
        )
        val base = AdjustmentStack("base", TargetType.CLIP, "clip")
        val layer = AdjustmentStack("layer", TargetType.ADJUSTMENT_LAYER, "layer", params = overlay, opacity = 1f)

        val merged = base.mergeWithAdjustmentLayer(layer)
        val fields = VideoAdjustmentParams::class.java.declaredFields
            .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) || it.isSynthetic }
        assertEquals("reflection field count must track the model", 75, fields.size)
        fields.forEach { field ->
            field.isAccessible = true
            val actual = field.get(merged)
            val expected = field.get(overlay)
            if (actual is FloatArray && expected is FloatArray) {
                assertEquals("${field.name} length", expected.size, actual.size)
                expected.indices.forEach { index -> assertEquals("${field.name}[$index]", expected[index], actual[index], 0.0001f) }
            } else {
                assertEquals("${field.name} must not be dropped", expected, actual)
            }
        }
    }
}
