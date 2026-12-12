package com.example.model.adjustments.engine

import com.example.model.adjustments.LogProfile
import com.example.model.adjustments.VideoAdjustmentParams
import org.junit.Assert.assertTrue
import org.junit.Test

class InputProfileActivationTest {
    @Test fun userSelectedInputProfileRunsAsColorTransformWithoutCreativeGrade() {
        val params = VideoAdjustmentParams.default().copy(inputLogProfile = LogProfile.SLOG3)
        assertTrue("Selected input interpretation is required color-management work", params.hasActiveColorTransform())
        assertTrue("Selected input interpretation must require a shader pass", params.hasActivePreviewEffect())
        org.junit.Assert.assertFalse("Neutral creative controls must remain independently disabled", params.hasActiveCreativeGrade())
    }

    @Test fun shaderHasSinglePassConversionBranchWhenCreativeGradeIsDisabled() {
        val shader = AdjustmentShaderSource.FRAGMENT_SHADER
        assertTrue(shader.contains("uGradeEnabled == 0 && uColorTransformEnabled == 0"))
        assertTrue(shader.contains("if (uGradeEnabled == 0)"))
        assertTrue(shader.contains("vec3 converted = decodeInput(color.rgb)"))
        assertTrue(shader.contains("fragColor = vec4(converted, color.a);"))
    }
}
