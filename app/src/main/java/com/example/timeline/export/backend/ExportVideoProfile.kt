package com.example.timeline.export.backend

import com.example.timeline.export.model.ExportCodec
import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.export.model.ExportSettings

internal enum class ExportVideoProfile { AVC_8_SDR_709, HEVC_8_SDR_709, HEVC_10_HLG_2020, HEVC_10_HDR10_PQ_2020, HEVC_10_SDR_MAIN10 }
internal fun resolveExportVideoProfile(settings: ExportSettings): ExportVideoProfile? = resolveExportVideoProfile(settings.codec, settings.bitDepth, settings.exportHDR, settings.colorOutput)

internal fun resolveExportVideoProfile(codec: ExportCodec, bitDepth: Int, hdr: Boolean, output: ExportColorSettings.ColorOutput): ExportVideoProfile? = when {
    codec == ExportCodec.H264 && bitDepth == 8 && output == ExportColorSettings.ColorOutput.Rec709 && !hdr -> ExportVideoProfile.AVC_8_SDR_709
    codec == ExportCodec.H265 && bitDepth == 8 && output == ExportColorSettings.ColorOutput.Rec709 && !hdr -> ExportVideoProfile.HEVC_8_SDR_709
    codec == ExportCodec.H265 && bitDepth == 10 && hdr && output == ExportColorSettings.ColorOutput.HLG -> ExportVideoProfile.HEVC_10_HLG_2020
    codec == ExportCodec.H265 && bitDepth == 10 && hdr && output == ExportColorSettings.ColorOutput.PQ -> ExportVideoProfile.HEVC_10_HDR10_PQ_2020
    codec == ExportCodec.H265 && bitDepth == 10 && !hdr && output in setOf(ExportColorSettings.ColorOutput.Rec709, ExportColorSettings.ColorOutput.Rec2020) -> ExportVideoProfile.HEVC_10_SDR_MAIN10
    else -> null
}

internal fun requiresAssignedInputLut(profile: com.example.model.adjustments.LogProfile, lutId: String?): Boolean =
    profile == com.example.model.adjustments.LogProfile.DLOG_M && lutId.isNullOrBlank()

internal fun hasProvableMain10SurfaceSupport(
    api: Int,
    main10: Boolean,
    abgr2101010: Boolean,
    yuvP010: Boolean = false,
    surfaceInput: Boolean = false
): Boolean = api >= 29 && main10 && (abgr2101010 || yuvP010 || surfaceInput)
internal fun hasProvableHdrSupport(api: Int, main10: Boolean, abgr2101010: Boolean, hdrEditing: Boolean): Boolean =
    api >= 33 && main10 && abgr2101010 && hdrEditing

/** Media3 1.11.1's SDR VideoFrameProcessor intermediate is RGBA/UNSIGNED_BYTE (8-bit). */
internal const val SDR_MAIN10_UNSUPPORTED_REASON =
    "SDR HEVC Main10 is unavailable in this Media3 effect path: SDR frames pass through RGBA/UNSIGNED_BYTE textures (8-bit precision). Choose AVC/HEVC 8-bit or intentionally select a supported HDR transfer; output profile alone cannot preserve 10-bit samples."
internal fun isSdrMain10EffectPathSupported(): Boolean = false
