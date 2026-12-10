package com.example.timeline.export.backend

import android.media.MediaFormat

internal enum class ColorSignalVerdict { MATCH, UNKNOWN, MISMATCH, CONFLICT }

internal data class ColorSignalCheck(
    val verdict: ColorSignalVerdict,
    val diagnostic: String,
)

/** FFmpeg's codec-parameter value is the exact CICP observation currently exposed by native probe. */
internal fun verifyColorSignal(
    name: String,
    expectedCicp: Int,
    ffmpegCodecParameterCicp: Int?,
    androidRawValue: Int?,
    androidCicp: Int?,
    androidMeaning: String,
): ColorSignalCheck {
    val ffmpegKnown = ffmpegCodecParameterCicp?.takeIf { it > 0 && it != 2 }
    val androidKnown = androidCicp?.takeIf { it > 0 && it != 2 }
    val verdict = when {
        ffmpegKnown != null && androidKnown != null && ffmpegKnown != androidKnown -> ColorSignalVerdict.CONFLICT
        ffmpegKnown != null && ffmpegKnown != expectedCicp -> ColorSignalVerdict.MISMATCH
        // Android enums can be generic (notably COLOR_TRANSFER_SDR_VIDEO); absent exact
        // Android-to-CICP mapping is unknown, never an inferred match or mismatch.
        ffmpegKnown == null -> ColorSignalVerdict.UNKNOWN
        else -> ColorSignalVerdict.MATCH
    }
    val diagnostic = "Output $name: requested CICP=$expectedCicp; " +
        "FFmpeg codec-parameter CICP=${ffmpegCodecParameterCicp ?: "absent"}; " +
        "Android raw=${androidRawValue ?: "absent"} ($androidMeaning), exact CICP=${androidCicp ?: "unmapped/absent"}; verdict=$verdict"
    return ColorSignalCheck(verdict, diagnostic)
}

internal fun ffmpegRangeToVerification(value: Int?): Int? = when (value) {
    1 -> 1 // AVCOL_RANGE_MPEG = limited
    2 -> 2 // AVCOL_RANGE_JPEG = full
    else -> null
}

internal fun androidColorRangeToVerification(value: Int?): Int? = when (value) {
    MediaFormat.COLOR_RANGE_LIMITED -> 1
    MediaFormat.COLOR_RANGE_FULL -> 2
    else -> null
}

internal fun androidColorRangeName(value: Int?): String = when (value) {
    null -> "absent"
    MediaFormat.COLOR_RANGE_LIMITED -> "COLOR_RANGE_LIMITED"
    MediaFormat.COLOR_RANGE_FULL -> "COLOR_RANGE_FULL"
    0 -> "unspecified"
    else -> "unknown Android range enum"
}

internal fun androidColorTransferName(value: Int?): String = when (value) {
    null -> "absent"
    MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "COLOR_TRANSFER_SDR_VIDEO (generic SDR curve; not an exact CICP mapping)"
    MediaFormat.COLOR_TRANSFER_HLG -> "COLOR_TRANSFER_HLG"
    MediaFormat.COLOR_TRANSFER_ST2084 -> "COLOR_TRANSFER_ST2084"
    0 -> "unspecified"
    else -> "unknown Android transfer enum"
}

internal fun androidColorStandardName(value: Int?): String = when (value) {
    null -> "absent"
    MediaFormat.COLOR_STANDARD_BT709 -> "COLOR_STANDARD_BT709"
    MediaFormat.COLOR_STANDARD_BT2020 -> "COLOR_STANDARD_BT2020"
    0 -> "unspecified"
    else -> "unknown Android standard enum"
}

internal fun androidColorStandardToCicp(value: Int?): Int? = when (value) {
    MediaFormat.COLOR_STANDARD_BT709 -> 1
    MediaFormat.COLOR_STANDARD_BT2020 -> 9
    else -> null
}

internal fun androidColorTransferToCicp(value: Int?): Int? = when (value) {
    // Android defines SDR_VIDEO as the SMPTE 170M curve used by multiple standards,
    // not an exact declaration of CICP transfer_characteristics=1 (BT.709).
    MediaFormat.COLOR_TRANSFER_HLG -> 18
    MediaFormat.COLOR_TRANSFER_ST2084 -> 16
    else -> null
}

internal fun colorSignalFailure(check: ColorSignalCheck): String = when (check.verdict) {
    ColorSignalVerdict.MATCH -> ""
    ColorSignalVerdict.UNKNOWN -> "${check.diagnostic}; cannot independently verify the requested signal."
    ColorSignalVerdict.MISMATCH -> "${check.diagnostic}; signal disagrees with the request."
    ColorSignalVerdict.CONFLICT -> "${check.diagnostic}; observed sources contradict each other."
}
