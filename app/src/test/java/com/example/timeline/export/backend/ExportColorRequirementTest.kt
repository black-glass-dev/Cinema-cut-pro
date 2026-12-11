package com.example.timeline.export.backend

import android.media.MediaFormat
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.media.VideoStreamInfo
import org.junit.Assert.assertEquals
import org.junit.AssertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExportColorRequirementTest {
    private fun stream(standard: Int = MediaFormat.COLOR_STANDARD_BT709,
                       transfer: Int = MediaFormat.COLOR_TRANSFER_SDR_VIDEO,
                       isHdr: Boolean = false, isLog: Boolean = false,
                       detected: String? = null) = VideoStreamInfo(
        codecName = "h264", codecMime = "video/avc", codecProfile = null, codecLevel = null,
        width = 64, height = 64, frameRate = null, bitDepth = 8, chromaSubsampling = "4:2:0",
        colorStandard = standard, colorTransfer = transfer, colorRange = MediaFormat.COLOR_RANGE_LIMITED,
        isHdr = isHdr, isLog = isLog, detectedLogProfile = detected,
        hardwareDecodeSupported = true, softwareDecodeSupported = true, requiresProxy = false,
        requiresTranscode = false
    )

    @Test fun known709IdentityAllowsUngradedAndGradedSelection() {
        val requirement = ExportColorRequirement.derive(stream(), VideoAdjustmentParams.default(), ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.IDENTITY, requirement.status)
        assertNull(requirement.exportError())
        assertEquals(ExportColorEffectPolicy.Effect.NONE, ExportColorEffectPolicy.select(requirement, false))
        assertEquals(ExportColorEffectPolicy.Effect.GRADING, ExportColorEffectPolicy.select(requirement, true))
    }

    @Test fun requiredConversionNeverSkipsUngradedClipAndMissingMatrixRejects() {
        val requirement = ExportColorRequirement.derive(stream(), null, ExportColorSettings.ColorOutput.Rec2020)
        assertEquals(ExportColorRequirement.Status.CONVERSION_REQUIRED, requirement.status)
        assertNotNull(requirement.exportError())
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, false))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, true))
        assertEquals(ExportColorEffectPolicy.Effect.COLOR_CONVERSION, ExportColorEffectPolicy.select(requirement, false, conversionMatrixAvailable = true))
        assertEquals(ExportColorEffectPolicy.Effect.GRADING_AND_COLOR_CONVERSION, ExportColorEffectPolicy.select(requirement, true, conversionMatrixAvailable = true))
    }

    @Test fun unknownAndVendorLogAreRejectedForBothMixedClipStates() {
        val unknown = ExportColorRequirement.derive(stream(standard = 0), null, ExportColorSettings.ColorOutput.Rec709)
        val vendorLog = ExportColorRequirement.derive(stream(isLog = true, detected = "vendor-log"), null, ExportColorSettings.ColorOutput.Rec709)
        for (requirement in listOf(unknown, vendorLog)) {
            assertEquals(ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED, requirement.status)
            assertNotNull(requirement.exportError())
            assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, false))
            assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, true))
        }
    }

    @Test fun mixedIdentityAndConversionClipsHaveIndependentDecisions() {
        val identity = ExportColorRequirement.derive(stream(), null, ExportColorSettings.ColorOutput.Rec709)
        val convert = ExportColorRequirement.derive(stream(), null, ExportColorSettings.ColorOutput.Rec2020)
        assertEquals(ExportColorEffectPolicy.Effect.NONE, ExportColorEffectPolicy.select(identity, false))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(convert, false))
    }
}
