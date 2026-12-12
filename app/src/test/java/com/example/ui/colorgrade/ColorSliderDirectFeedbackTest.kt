package com.example.ui.colorgrade

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorSliderDirectFeedbackTest {
    @Test fun activeDragDisplaysPointerValueInsteadOfLaggingModelValue() {
        assertEquals(0.91f, sliderVisualValue(dragging = true, dragValue = 0.91f, modelValue = 0.12f), 0f)
    }

    @Test fun settledSliderDisplaysLatestModelValue() {
        assertEquals(-0.42f, sliderVisualValue(dragging = false, dragValue = 0.91f, modelValue = -0.42f), 0f)
    }
}
