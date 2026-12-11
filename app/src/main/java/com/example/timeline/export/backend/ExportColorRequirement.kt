package com.example.timeline.export.backend

import android.media.MediaFormat
import com.example.model.adjustments.ColorSpaceProfile
import com.example.model.adjustments.LogProfile
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.media.VideoStreamInfo

/** Export-only gate; it does not change serialized project color settings or preview behavior. */
internal data class ExportColorRequirement(
    val status: Status,
    val sourceInterpretation: String,
    val outputInterpretation: String,
    val evidenceProvenance: String,
    val reason: String? = null
) {
    enum class Status { IDENTITY, CONVERSION_REQUIRED, UNKNOWN_OR_UNSUPPORTED }

    fun exportError(): String? = when (status) {
        Status.IDENTITY -> null
        Status.CONVERSION_REQUIRED -> reason ?: "Color conversion from $sourceInterpretation to $outputInterpretation is required but is not validated on this export path."
        Status.UNKNOWN_OR_UNSUPPORTED -> reason ?: "Source color interpretation is unknown or unsupported; export is blocked rather than guessing."
    }

    companion object {
        /** Android SDR_VIDEO is generic; identity requires an explicit exact-CICP evidence bit. */
        fun derive(
            stream: VideoStreamInfo?,
            params: VideoAdjustmentParams?,
            output: ExportColorSettings.ColorOutput
        ): ExportColorRequirement {
            val target = output.name
            val userLog = params?.inputLogProfile?.takeIf { it != LogProfile.NONE }
            if (userLog != null) {
                val knownCurve = userLog in setOf(
                    LogProfile.SLOG2, LogProfile.SLOG3, LogProfile.CLOG, LogProfile.CLOG2,
                    LogProfile.CLOG3, LogProfile.VLOG, LogProfile.LOGC, LogProfile.NLOG,
                    LogProfile.DLOG, LogProfile.BMD_FILM
                )
                val source = "user-selected $userLog / ${params.inputColorSpace}"
                return if (!knownCurve) unknown(source, target,
                    "The selected input profile $userLog has no validated export curve; no vendor curve is inferred.")
                else ExportColorRequirement(
                    Status.CONVERSION_REQUIRED, source, target,
                    "explicit project inputLogProfile and inputColorSpace take precedence over generic track signaling",
                    "The selected Log interpretation is explicit, but its export conversion is not validated."
                )
            }

            if (stream == null) return unknown("missing video stream metadata", target, "No video stream metadata is available.")
            val source = "Android standard=${stream.colorStandard}, transfer=${stream.colorTransfer}, range=${stream.colorRange}; native CICP=${stream.nativeColorPrimariesCicp}/${stream.nativeColorTransferCicp}/${stream.nativeColorMatrixCicp}, range=${stream.nativeColorRange}"
            if (stream.colorEvidenceConflict) return unknown(source, target,
                "Android MediaExtractor and native FFmpeg color evidence conflict; reanalyze or choose a source interpretation.")
            val hdr = stream.isHdr || stream.colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                stream.colorTransfer == MediaFormat.COLOR_TRANSFER_HLG ||
                stream.nativeColorTransferCicp == 16 || stream.nativeColorTransferCicp == 18
            if (hdr) return unknown("HDR $source", target, "HDR source interpretation is unsupported by this export conversion gate.")
            if (stream.isLog) return unknown("${stream.detectedLogProfile ?: "unidentified Log"} ($source)", target,
                "Track metadata indicates Log but no explicit supported user input profile is assigned. Assign the curve; do not infer it from vendor metadata.")

            // A non-default explicit project input primaries choice is a user interpretation,
            // not proof that the track metadata agrees. Require conversion (and currently reject).
            val userSpace = params?.inputColorSpace?.takeIf { it != ColorSpaceProfile.REC_709 }
            if (userSpace != null) return ExportColorRequirement(
                Status.CONVERSION_REQUIRED, "user assumption: $userSpace", target,
                "user-selected project inputColorSpace assumption; not detected metadata; source tags are retained separately",
                "The user-selected source interpretation is an assumption, not proof of the source signal; its conversion is not validated for export."
            )

            val primaries709 = stream.colorStandard == MediaFormat.COLOR_STANDARD_BT709 || stream.nativeColorPrimariesCicp == 1
            val genericSdr = stream.colorTransfer == MediaFormat.COLOR_TRANSFER_SDR_VIDEO || stream.nativeColorTransferCicp == 1
            val exact709 = stream.exactCicp709 ||
                (stream.nativeColorPrimariesCicp == 1 && stream.nativeColorTransferCicp == 1 &&
                    stream.nativeColorMatrixCicp == 1 && stream.nativeColorRange in setOf(1, 2))
            if (primaries709 && genericSdr && exact709) {
                val provenance = stream.colorEvidenceProvenance ?: "exact CICP BT.709 primaries/transfer/matrix/range evidence"
                return when {
                    output != ExportColorSettings.ColorOutput.Rec709 -> ExportColorRequirement(
                        Status.CONVERSION_REQUIRED, "Rec.709 SDR", target, provenance,
                        "The selected output requires a Rec.709-to-$target conversion that is not validated for export."
                    )
                    stream.nativeColorRange == 1 -> ExportColorRequirement(
                        Status.IDENTITY, "Rec.709 SDR limited-range", "Rec.709 SDR limited-range", provenance
                    )
                    else -> ExportColorRequirement(
                        Status.CONVERSION_REQUIRED, "Rec.709 SDR full-range", "Rec.709 SDR limited-range", provenance,
                        "A full-to-limited range conversion is required but is not validated for export."
                    )
                }
            }
            if (primaries709 && genericSdr) return unknown("BT.709 primaries with generic Android SDR_VIDEO transfer", target,
                "Android SDR_VIDEO does not establish exact CICP BT.709 transfer semantics; source identity is unverified.")
            return unknown(source, target, "Source transfer/primaries are missing, generic, or unsupported; export is blocked rather than assuming Rec.709.")
        }

        private fun unknown(source: String, target: String, reason: String) = ExportColorRequirement(
            Status.UNKNOWN_OR_UNSUPPORTED, source, target, "project interpretation plus Android stream metadata", reason
        )
    }
}

/** Shared by validation and real Media3 effect selection. */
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

    /** True only for decisions that require the shared render effect; REJECT must fail closed. */
    fun requiresRenderEffect(effect: Effect): Boolean = when (effect) {
        Effect.GRADING, Effect.COLOR_CONVERSION, Effect.GRADING_AND_COLOR_CONVERSION -> true
        Effect.NONE, Effect.REJECT -> false
    }
}
