package com.example.ui.colorgrade

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorSliderMotionPolicyTest {
    @Test fun dragTracksFingerInsteadOfTrailingAnimatedValue() {
        assertEquals(0.82f, sliderFillFraction(true, 0.82f, 0.31f), 0f)
    }

    @Test fun programmaticResetAndSelectionCanUseSettledAnimation() {
        assertEquals(0f, sliderFillFraction(false, 0.76f, 0f), 0f)
    }
}
