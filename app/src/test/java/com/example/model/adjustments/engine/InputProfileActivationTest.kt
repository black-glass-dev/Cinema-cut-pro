package com.example.model.adjustments.engine

import com.example.model.adjustments.LogProfile
import com.example.model.adjustments.VideoAdjustmentParams
import org.junit.Assert.assertTrue
import org.junit.Test

class InputProfileActivationTest {
    @Test fun userSelectedInputProfileActivatesProductionEffectWithoutCreativeGrade() {
        val params = VideoAdjustmentParams.default().copy(inputLogProfile = LogProfile.SLOG3)
        assertTrue("A selected input interpretation must not be bypassed as an ungraded frame", params.hasActivePreviewEffect())
    }
}
