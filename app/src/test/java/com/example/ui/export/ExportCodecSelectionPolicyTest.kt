package com.example.ui.export

import com.example.timeline.export.model.ExportColorSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportCodecSelectionPolicyTest {
    @Test fun rec2020SdrMain10OptionIsUnavailableUntilThePipelineSupportsIt() {
        assertFalse(canSelectRec2020Sdr10Bit())
    }

    @Test fun main10PillIsUnavailableForSdrModesAndAvailableOnlyForExplicitHdrModes() {
        assertFalse(canSelectMain10ForCurrentColorMode(false, ExportColorSettings.ColorOutput.Rec709))
        assertFalse(canSelectMain10ForCurrentColorMode(false, ExportColorSettings.ColorOutput.Rec2020))
        assertFalse(canSelectMain10ForCurrentColorMode(true, ExportColorSettings.ColorOutput.Rec709))
        assertTrue(canSelectMain10ForCurrentColorMode(true, ExportColorSettings.ColorOutput.HLG))
        assertTrue(canSelectMain10ForCurrentColorMode(true, ExportColorSettings.ColorOutput.PQ))
    }
}
