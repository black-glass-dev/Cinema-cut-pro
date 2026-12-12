package com.example.ui.colorgrade

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorGradeNavigationStateTest {
    @Test fun preservesRequestedTabOrderAndDefault() {
        assertEquals(
            listOf("Transform", "Basic", "Curves", "Wheels", "HSL", "LUT", "Balance", "Effects", "Scopes"),
            COLOR_GRADE_TABS
        )
        assertEquals("Basic", COLOR_GRADE_TABS[DEFAULT_COLOR_GRADE_TAB])
    }
}
