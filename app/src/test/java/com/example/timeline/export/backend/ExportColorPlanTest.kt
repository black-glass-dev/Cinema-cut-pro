package com.example.timeline.export.backend

import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.export.preset.SocialExportPresets
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportColorPlanTest {
    @Test fun rec709PlanIsExplicitAndDoesNotChangeSettingsSerialization() {
        val settings = SocialExportPresets.youtube1080p("project", "color-plan-test")
        val plan = ExportColorPlan.from(settings)
        assertEquals(1, plan.expectedPrimariesCicp)
        assertEquals(1, plan.expectedTransferCicp)
        assertEquals(1, plan.expectedMatrixCicp)
        assertEquals(false, plan.expectedFullRange)
        assertEquals(ExportColorSettings.ColorOutput.Rec709, settings.colorOutput)
    }
}
