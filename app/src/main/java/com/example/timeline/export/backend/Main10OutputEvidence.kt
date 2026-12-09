package com.example.timeline.export.backend

internal enum class Main10EvidenceVerdict { VERIFIED, MISMATCH, CONFLICT, UNKNOWN }

/**
 * Combines independent output evidence. Android profile integers are compared only against
 * Android profile integers supplied for the requested profile; FFmpeg's mapped HEVC IDC and
 * component depths are evaluated separately. Zero/null values mean unavailable, never 8/10.
 */
internal fun classifyMain10OutputEvidence(
    androidProfile: Int?,
    expectedAndroidProfiles: Set<Int>,
    ffmpegHevcProfileIdc: Int?,
    lumaBitDepth: Int?,
    chromaBitDepth: Int?,
    chromaFormatIdc: Int?,
): Main10EvidenceVerdict {
    val profile = ffmpegHevcProfileIdc?.takeIf { it > 0 }
    val luma = lumaBitDepth?.takeIf { it > 0 }
    val chroma = chromaBitDepth?.takeIf { it > 0 }
    val format = chromaFormatIdc?.takeIf { it in 1..3 }

    if (profile != null && profile != 1 && profile != 2) return Main10EvidenceVerdict.MISMATCH
    val anyEightBit = luma == 8 || chroma == 8
    val anyTenBit = luma == 10 || chroma == 10
    if (profile == 1 && anyTenBit) return Main10EvidenceVerdict.CONFLICT
    if (profile == 1 && anyEightBit && !anyTenBit) return Main10EvidenceVerdict.MISMATCH
    if ((profile == 2 && anyEightBit) || (anyTenBit && (luma == 8 || chroma == 8))) return Main10EvidenceVerdict.CONFLICT
    if ((luma != null && luma != 10) || (chroma != null && chroma != 10)) return Main10EvidenceVerdict.MISMATCH

    if (androidProfile != null && androidProfile !in expectedAndroidProfiles) {
        return if (profile == 2 && luma == 10 && chroma == 10 && format != null) {
            Main10EvidenceVerdict.CONFLICT
        } else Main10EvidenceVerdict.MISMATCH
    }
    if (profile == 2 && luma == 10 && chroma == 10 && format != null) {
        return Main10EvidenceVerdict.VERIFIED
    }
    return Main10EvidenceVerdict.UNKNOWN
}
