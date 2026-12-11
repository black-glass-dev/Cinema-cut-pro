package com.example.timeline.export.backend

import android.media.MediaFormat
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.media.VideoStreamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExportColorRequirementTest {
    private fun stream(standard: Int = MediaFormat.COLOR_STANDARD_BT709,
                       transfer: Int = MediaFormat.COLOR_TRANSFER_SDR_VIDEO,
                       isHdr: Boolean = false, isLog: Boolean = false,
                       detected: String? = null,
                       exactCicp709: Boolean = false) = VideoStreamInfo(
        codecName = "h264", codecMime = "video/avc", codecProfile = null, codecLevel = null,
        width = 64, height = 64, frameRate = null, bitDepth = 8, chromaSubsampling = "4:2:0",
        colorStandard = standard, colorTransfer = transfer, colorRange = MediaFormat.COLOR_RANGE_LIMITED,
        isHdr = isHdr, isLog = isLog, detectedLogProfile = detected,
        hardwareDecodeSupported = true, softwareDecodeSupported = true, requiresProxy = false,
        requiresTranscode = false, exactCicp709 = exactCicp709
    )

    @Test fun known709IdentityAllowsUngradedAndGradedSelection() {
        val requirement = ExportColorRequirement.derive(stream(exactCicp709 = true), VideoAdjustmentParams.default(), ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.IDENTITY, requirement.status)
        assertNull(requirement.exportError())
        assertEquals(ExportColorEffectPolicy.Effect.NONE, ExportColorEffectPolicy.select(requirement, false))
        assertEquals(ExportColorEffectPolicy.Effect.GRADING, ExportColorEffectPolicy.select(requirement, true))
    }

    @Test fun requiredConversionNeverSkipsUngradedClipAndMissingMatrixRejects() {
        val log = VideoAdjustmentParams.default().copy(inputLogProfile = com.example.model.adjustments.LogProfile.SLOG3)
        val requirement = ExportColorRequirement.derive(stream(), log, ExportColorSettings.ColorOutput.Rec2020)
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

    @Test fun genericSdrIsNotPromotedToExact709Identity() {
        val generic = ExportColorRequirement.derive(stream(), null, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED, generic.status)
        assertEquals("Android SDR_VIDEO does not establish exact CICP BT.709 transfer semantics; source identity is unverified.", generic.reason)
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(generic, false))
    }

    @Test fun explicitLogAssignmentWinsOverGenericSdrButConversionRemainsBlocked() {
        val userSelected = VideoAdjustmentParams.default().copy(inputLogProfile = com.example.model.adjustments.LogProfile.SLOG3)
        val requirement = ExportColorRequirement.derive(stream(), userSelected, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.CONVERSION_REQUIRED, requirement.status)
        assertEquals("explicit project inputLogProfile and inputColorSpace take precedence over generic track signaling", requirement.evidenceProvenance)
        assertNotNull(requirement.exportError())
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, false))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, true))
    }

    @Test fun mixedKnownAndUnknownClipsMakeIndependentDecisions() {
        val exactIdentity = ExportColorRequirement.derive(stream(exactCicp709 = true), null, ExportColorSettings.ColorOutput.Rec709)
        val unknown = ExportColorRequirement.derive(stream(standard = 0), null, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorEffectPolicy.Effect.NONE, ExportColorEffectPolicy.select(exactIdentity, false))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(unknown, false))
    }

    @Test fun defaultLegacyProjectDoesNotBecomeEvidenceOfInputInterpretation() {
        // Defaults added to older serialized projects remain non-evidence; the stream must independently prove identity.
        val requirement = ExportColorRequirement.derive(stream(), VideoAdjustmentParams.default(), ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED, requirement.status)
        assertNotNull(requirement.exportError())
    }
}
