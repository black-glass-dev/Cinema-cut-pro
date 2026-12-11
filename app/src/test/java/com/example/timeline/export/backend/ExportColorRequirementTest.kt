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
                       detected: String? = null) = VideoStreamInfo(
        codecName = "h264", codecMime = "video/avc", codecProfile = null, codecLevel = null,
        width = 64, height = 64, frameRate = null, bitDepth = 8, chromaSubsampling = "4:2:0",
        colorStandard = standard, colorTransfer = transfer, colorRange = MediaFormat.COLOR_RANGE_LIMITED,
        isHdr = isHdr, isLog = isLog, detectedLogProfile = detected,
        hardwareDecodeSupported = true, softwareDecodeSupported = true, requiresProxy = false,
        requiresTranscode = false
    )

    @Test fun exportColorSelectionUsesVideoOrdinalZeroInsteadOfFirstContainerListedStream() {
        val laterVideo = stream().copy(
            sourceVideoOrdinal = 1,
            nativeColorPrimariesCicp = 1,
            nativeColorTransferCicp = 1,
            nativeColorMatrixCicp = 1,
            nativeColorRange = 1
        )
        val primaryVideo = stream(standard = 0).copy(sourceVideoOrdinal = 0)
        val streams = listOf(laterVideo, primaryVideo)

        assertEquals(primaryVideo, primaryVideoStream(streams))
        val requirement = ExportColorRequirement.derive(
            primaryVideoStream(streams), null, ExportColorSettings.ColorOutput.Rec709
        )
        assertEquals(ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED, requirement.status)
        // The incorrectly chosen later stream would have made this source appear exact 709.
        assertEquals(
            ExportColorRequirement.Status.IDENTITY,
            ExportColorRequirement.derive(laterVideo, null, ExportColorSettings.ColorOutput.Rec709).status
        )
    }

    @Test fun known709IdentityAllowsUngradedAndGradedSelection() {
        val known = stream().copy(nativeColorPrimariesCicp = 1, nativeColorTransferCicp = 1, nativeColorMatrixCicp = 1, nativeColorRange = 1)
        val requirement = ExportColorRequirement.derive(known, VideoAdjustmentParams.default(), ExportColorSettings.ColorOutput.Rec709)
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
        // Regression for the old export branch: it attached an effect only for GRADING,
        // silently bypassing an ungraded clip that required conversion.
        assertEquals(true, ExportColorEffectPolicy.requiresRenderEffect(
            ExportColorEffectPolicy.select(requirement, false, conversionMatrixAvailable = true)
        ))
        assertEquals(true, ExportColorEffectPolicy.requiresRenderEffect(
            ExportColorEffectPolicy.select(requirement, true, conversionMatrixAvailable = true)
        ))
        assertEquals(false, ExportColorEffectPolicy.requiresRenderEffect(ExportColorEffectPolicy.Effect.NONE))
        assertEquals(false, ExportColorEffectPolicy.requiresRenderEffect(ExportColorEffectPolicy.Effect.REJECT))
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

    @Test fun exactNativeCicpEvidenceReachesIdentityPlanThroughProductionEvidenceParser() {
        val parsed = com.example.timeline.media.NativeStreamColorEvidence.parse(
            "{\"evidenceSource\":\"ffmpeg_avstream_codec_parameters\",\"videoOrdinal\":0,\"streamIndex\":0,\"primaries\":1,\"transfer\":1,\"matrix\":1,\"range\":1}",
            expectedVideoOrdinal = 0, androidStandard = MediaFormat.COLOR_STANDARD_BT709,
            androidTransfer = MediaFormat.COLOR_TRANSFER_SDR_VIDEO, androidRange = MediaFormat.COLOR_RANGE_LIMITED
        )!!
        val native = stream().copy(
            nativeColorPrimariesCicp = parsed.primariesCicp,
            nativeColorTransferCicp = parsed.transferCicp,
            nativeColorMatrixCicp = parsed.matrixCicp,
            nativeColorRange = parsed.range,
            nativeStreamIndex = parsed.streamIndex,
            colorEvidenceProvenance = parsed.provenance,
            colorEvidenceConflict = parsed.conflictsWithAndroid
        )
        val requirement = ExportColorRequirement.derive(native, null, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.IDENTITY, requirement.status)
        assertEquals("ffmpeg_avstream_codec_parameters videoOrdinal=0 avStream=0", requirement.evidenceProvenance)
        assertNull(com.example.timeline.media.NativeStreamColorEvidence.parse(
            "{\"videoOrdinal\":0,\"primaries\":1,\"transfer\":1,\"matrix\":1,\"range\":1}",
            expectedVideoOrdinal = 1, androidStandard = null, androidTransfer = null, androidRange = null
        ))
    }

    @Test fun conflictingNativeAndAndroidSignalsRemainUnknown() {
        val parsedConflict = com.example.timeline.media.NativeStreamColorEvidence.parse(
            "{\"videoOrdinal\":0,\"streamIndex\":0,\"primaries\":9,\"transfer\":16,\"matrix\":9,\"range\":1}",
            expectedVideoOrdinal = 0, androidStandard = MediaFormat.COLOR_STANDARD_BT709,
            androidTransfer = MediaFormat.COLOR_TRANSFER_SDR_VIDEO, androidRange = MediaFormat.COLOR_RANGE_LIMITED
        )!!
        val conflict = stream().copy(
            nativeColorPrimariesCicp = parsedConflict.primariesCicp,
            nativeColorTransferCicp = parsedConflict.transferCicp,
            nativeColorMatrixCicp = parsedConflict.matrixCicp,
            nativeColorRange = parsedConflict.range,
            colorEvidenceProvenance = parsedConflict.provenance,
            colorEvidenceConflict = parsedConflict.conflictsWithAndroid
        )
        val requirement = ExportColorRequirement.derive(conflict, null, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED, requirement.status)
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, false))
    }

    @Test fun taggedRec709FullRangeRequiresUnimplementedRangeConversion() {
        val fullRange = stream().copy(
            nativeColorPrimariesCicp = 1, nativeColorTransferCicp = 1,
            nativeColorMatrixCicp = 1, nativeColorRange = 2
        )
        val requirement = ExportColorRequirement.derive(fullRange, null, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.CONVERSION_REQUIRED, requirement.status)
        org.junit.Assert.assertTrue(requirement.exportError()!!.contains("full-to-limited"))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, false))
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
        val exactIdentity = ExportColorRequirement.derive(stream().copy(nativeColorPrimariesCicp = 1, nativeColorTransferCicp = 1, nativeColorMatrixCicp = 1, nativeColorRange = 1), null, ExportColorSettings.ColorOutput.Rec709)
        val unknown = ExportColorRequirement.derive(stream(standard = 0), null, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorEffectPolicy.Effect.NONE, ExportColorEffectPolicy.select(exactIdentity, false))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(unknown, false))
    }

    @Test fun explicitInputSpaceIsReportedAsAssumptionNotDetectedEvidence() {
        val assumed = VideoAdjustmentParams.default().copy(inputColorSpace = com.example.model.adjustments.ColorSpaceProfile.REC_2020)
        val requirement = ExportColorRequirement.derive(stream(), assumed, ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.CONVERSION_REQUIRED, requirement.status)
        org.junit.Assert.assertTrue(requirement.sourceInterpretation.startsWith("user assumption:"))
        org.junit.Assert.assertTrue(requirement.evidenceProvenance.contains("not detected metadata"))
        assertEquals(ExportColorEffectPolicy.Effect.REJECT, ExportColorEffectPolicy.select(requirement, false))
    }

    @Test fun defaultLegacyProjectDoesNotBecomeEvidenceOfInputInterpretation() {
        // Defaults added to older serialized projects remain non-evidence; the stream must independently prove identity.
        val requirement = ExportColorRequirement.derive(stream(), VideoAdjustmentParams.default(), ExportColorSettings.ColorOutput.Rec709)
        assertEquals(ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED, requirement.status)
        assertNotNull(requirement.exportError())
    }
}
