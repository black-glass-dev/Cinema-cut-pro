package com.example.timeline.export.backend

import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.export.model.ExportSettings
import com.example.timeline.media.VideoStreamInfo

/**
 * Resolve the first decoded video stream consistently for planning and effect selection.
 * Metadata lists may arrive in container stream-index order rather than video ordinal order;
 * sourceVideoOrdinal is the identity used by the native probe and Android analyzer.
 */
internal fun primaryVideoStream(streams: List<VideoStreamInfo>): VideoStreamInfo? =
    streams.firstOrNull { it.sourceVideoOrdinal == 0 } ?: streams.firstOrNull()

/** A snapshot of source observations; null remains unknown and is never filled from a guess. */
internal data class SourceColorEvidence(
    val androidColorStandard: Int?,
    val androidColorTransfer: Int?,
    val androidColorRange: Int?,
    val nativePrimariesCicp: Int?,
    val nativeTransferCicp: Int?,
    val nativeMatrixCicp: Int?,
    val nativeRange: Int?,
    val sourceVideoOrdinal: Int,
    val nativeStreamIndex: Int?,
    val colorEvidenceConflict: Boolean,
    val exactCicp709: Boolean,
    val probedBitDepth: Int?,
    val evidenceSource: String?,

) {
    companion object {
        fun from(stream: VideoStreamInfo) = SourceColorEvidence(
            androidColorStandard = stream.colorStandard,
            androidColorTransfer = stream.colorTransfer,
            androidColorRange = stream.colorRange,
            nativePrimariesCicp = stream.nativeColorPrimariesCicp,
            nativeTransferCicp = stream.nativeColorTransferCicp,
            nativeMatrixCicp = stream.nativeColorMatrixCicp,
            nativeRange = stream.nativeColorRange,
            sourceVideoOrdinal = stream.sourceVideoOrdinal,
            nativeStreamIndex = stream.nativeStreamIndex,
            colorEvidenceConflict = stream.colorEvidenceConflict,
            exactCicp709 = stream.exactCicp709,
            probedBitDepth = stream.bitDepth,
            evidenceSource = stream.colorEvidenceProvenance,
        )
    }
}

/** Derived export intent; it describes requirements, not evidence that the encoder honored them. */
internal data class ExportColorPlan(
    val expectedPrimariesCicp: Int,
    val expectedTransferCicp: Int,
    val expectedMatrixCicp: Int,
    val expectedFullRange: Boolean,
) {
    companion object {
        fun from(settings: ExportSettings): ExportColorPlan {
            val rec2020 = settings.colorOutput != ExportColorSettings.ColorOutput.Rec709
            val transfer = when {
                settings.exportHDR && settings.colorOutput == ExportColorSettings.ColorOutput.HLG -> 18
                settings.exportHDR && settings.colorOutput == ExportColorSettings.ColorOutput.PQ -> 16
                else -> 1
            }
            val primaries = if (rec2020) 9 else 1
            // Current MP4 AVC/HEVC output policy is video-range. No implicit range conversion
            // is represented here; verification separately checks available signaling.
            return ExportColorPlan(primaries, transfer, primaries, expectedFullRange = false)
        }
    }
}
