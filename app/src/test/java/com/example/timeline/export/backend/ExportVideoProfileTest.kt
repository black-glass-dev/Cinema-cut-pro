package com.example.timeline.export.backend

import com.example.timeline.export.model.ExportCodec
import com.example.timeline.export.model.ExportColorSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportVideoProfileTest {
    private val rec709 = ExportColorSettings.ColorOutput.Rec709
    @Test fun resolvesAllFiveSupportedProfilesAndRejectsUnlistedProfiles() {
        assertEquals(ExportVideoProfile.AVC_8_SDR_709, resolveExportVideoProfile(ExportCodec.H264, 8, false, rec709))
        assertEquals(ExportVideoProfile.HEVC_8_SDR_709, resolveExportVideoProfile(ExportCodec.H265, 8, false, rec709))
        assertEquals(ExportVideoProfile.HEVC_10_HLG_2020, resolveExportVideoProfile(ExportCodec.H265, 10, true, ExportColorSettings.ColorOutput.HLG))
        assertEquals(ExportVideoProfile.HEVC_10_HDR10_PQ_2020, resolveExportVideoProfile(ExportCodec.H265, 10, true, ExportColorSettings.ColorOutput.PQ))
        assertEquals(ExportVideoProfile.HEVC_10_SDR_MAIN10, resolveExportVideoProfile(ExportCodec.H265, 10, false, ExportColorSettings.ColorOutput.Rec2020))
        assertNull(resolveExportVideoProfile(ExportCodec.H264, 10, false, rec709))
    }

    @Test fun sdrMain10IsBlockedUntilTheMedia3SdrEffectGraphHasHighPrecisionStorage() {
        assertFalse(isSdrMain10EffectPathSupported())
        assertTrue(SDR_MAIN10_UNSUPPORTED_REASON.contains("RGBA/UNSIGNED_BYTE"))
        assertTrue(SDR_MAIN10_UNSUPPORTED_REASON.contains("Choose AVC/HEVC 8-bit"))
        assertEquals(ExportVideoProfile.HEVC_10_HLG_2020, resolveExportVideoProfile(ExportCodec.H265, 10, true, ExportColorSettings.ColorOutput.HLG))
        assertEquals(ExportVideoProfile.HEVC_10_HDR10_PQ_2020, resolveExportVideoProfile(ExportCodec.H265, 10, true, ExportColorSettings.ColorOutput.PQ))
    }

    @Test fun lutRequiredLogCannotExportWithoutAssignedCube() {
        assertTrue(requiresAssignedInputLut(com.example.model.adjustments.LogProfile.DLOG_M, null))
        assertTrue(requiresAssignedInputLut(com.example.model.adjustments.LogProfile.DLOG_M, "  "))
        assertFalse(requiresAssignedInputLut(com.example.model.adjustments.LogProfile.DLOG_M, "cube-1"))
        assertFalse(requiresAssignedInputLut(com.example.model.adjustments.LogProfile.SLOG3, null))
    }

    @Test fun main10AndHdrAreFailClosedOnDeviceCapabilityAndOs() {
        assertTrue(hasProvableMain10SurfaceSupport(31, true, true))
        assertFalse(hasProvableMain10SurfaceSupport(28, true, true))
        assertFalse(hasProvableMain10SurfaceSupport(33, false, true))
        assertFalse(hasProvableMain10SurfaceSupport(33, true, false))
        assertTrue(hasProvableMain10SurfaceSupport(29, true, false, yuvP010 = true))
        assertTrue(hasProvableMain10SurfaceSupport(29, true, false, surfaceInput = true))
        assertFalse(hasProvableMain10SurfaceSupport(28, true, false, yuvP010 = true))
        assertFalse(hasProvableMain10SurfaceSupport(29, true, false))
        assertTrue(hasProvableHdrSupport(33, true, true, true))
        assertFalse(hasProvableHdrSupport(32, true, true, true))
        assertFalse(hasProvableHdrSupport(33, true, true, false))
        assertFalse(hasProvableHdrSupport(33, true, false, true))
    }
}
