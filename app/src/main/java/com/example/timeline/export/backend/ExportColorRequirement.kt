package com.example.timeline.export.backend

import android.media.MediaFormat
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.media.VideoStreamInfo

/** Export-only gate. This deliberately does not change serialized project color settings or preview. */
internal data class ExportColorRequirement(
    val status: Status,
    val sourceInterpretation: String,
    val outputInterpretation: String,
    val evidenceProvenance: String,
    val reason: String? = null
) {
    enum class Status { IDENTITY, CONVERSION_REQUIRED, UNKNOWN_OR_UNSUPPORTED }

    /** Reject non-identity conversions until an export-specific pixel path is validated end-to-end. */
    fun exportError(): String? = when (status) {
        Status.IDENTITY -> null
        Status.CONVERSION_REQUIRED -> "Color conversion from $sourceInterpretation to $outputInterpretation is required but is not validated on this export path."
        Status.UNKNOWN_OR_UNSUPPORTED -> reason ?: "Source color interpretation is unknown or unsupported; export is blocked rather than guessing."
    }

    companion object {
        fun derive(stream: VideoStreamInfo?, params: VideoAdjustmentParams?, output: ExportColorSettings.ColorOutput): ExportColorRequirement {
            val outputName = output.name
            if (stream == null) return unknown("missing video stream metadata", outputName, "No video stream metadata is available.")
            val source = when {
                stream.isLog -> "Log(${stream.detectedLogProfile ?: "unidentified vendor Log"})"
                stream.isHdr || stream.colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 || stream.colorTransfer == MediaFormat.COLOR_TRANSFER_HLG -> "HDR transfer=${stream.colorTransfer}"
                stream.colorStandard == MediaFormat.COLOR_STANDARD_BT709 && stream.colorTransfer == MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "Rec.709 SDR"
                else -> "unverified standard=${stream.colorStandard}, transfer=${stream.colorTransfer}, range=${stream.colorRange}"
            }
            if (stream.isLog) return unknown(source, outputName,
                if (stream.detectedLogProfile.isNullOrBlank() || stream.detectedLogProfile == "vendor-log") "Log source has no recognized curve; assign an explicit supported input profile. Vendor Log curves are never inferred." else "Log input conversion is not validated for export.")
            if (stream.isHdr || stream.colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 || stream.colorTransfer == MediaFormat.COLOR_TRANSFER_HLG) {
                return unknown(source, outputName, "HDR source conversion is not covered by this SDR export conversion gate.")
            }
            val known709 = stream.colorStandard == MediaFormat.COLOR_STANDARD_BT709 && stream.colorTransfer == MediaFormat.COLOR_TRANSFER_SDR_VIDEO
            if (!known709) return unknown(source, outputName, "Source SDR primaries/transfer are not explicitly verified as Rec.709.")
            val intended = params?.takeIf { it.inputLogProfile != com.example.model.adjustments.LogProfile.NONE }
            if (intended != null) return unknown("${intended.inputLogProfile} / ${intended.inputColorSpace}", outputName,
                "Project grading declares a Log input while stream evidence declares Rec.709 SDR; conflicting interpretations are blocked.")
            return if (output == ExportColorSettings.ColorOutput.Rec709) ExportColorRequirement(
                Status.IDENTITY, source, "Rec.709 SDR", "MediaFormat standard/transfer metadata"
            ) else ExportColorRequirement(Status.CONVERSION_REQUIRED, source, outputName,
                "MediaFormat standard/transfer metadata and selected export target")
        }

        private fun unknown(source: String, output: String, why: String) = ExportColorRequirement(
            Status.UNKNOWN_OR_UNSUPPORTED, source, output, "video stream metadata", why
        )
    }
}

/** Isolated decision logic used before constructing Media3 effects; matrices are never silently defaulted. */
internal object ExportColorEffectPolicy {
    enum class Effect { NONE, GRADING, COLOR_CONVERSION, GRADING_AND_COLOR_CONVERSION, REJECT }
    fun select(requirement: ExportColorRequirement, gradingActive: Boolean, conversionMatrixAvailable: Boolean = false): Effect {
        if (requirement.status == ExportColorRequirement.Status.UNKNOWN_OR_UNSUPPORTED) return Effect.REJECT
        if (requirement.status == ExportColorRequirement.Status.CONVERSION_REQUIRED) {
            if (!conversionMatrixAvailable) return Effect.REJECT
            return if (gradingActive) Effect.GRADING_AND_COLOR_CONVERSION else Effect.COLOR_CONVERSION
        }
        return if (gradingActive) Effect.GRADING else Effect.NONE
    }
}
