package com.example.timeline.export.backend

internal enum class EightBitEvidenceVerdict { VERIFIED, MISMATCH, CONFLICT, UNKNOWN }

/** Fail-closed evidence classification for AVC/HEVC 8-bit outputs. */
internal fun classifyEightBitOutputEvidence(
    androidProfile: Int?,
    expectedAndroidProfiles: Set<Int>,
    ffmpegProfileIdc: Int?,
    descriptorLumaDepth: Int?,
    descriptorChromaDepth: Int?,
    spsLumaDepth: Int? = null,
    spsChromaDepth: Int? = null,
    requireHevcSps: Boolean = false,
    evidenceConflict: Boolean = false
): EightBitEvidenceVerdict {
    if (evidenceConflict) return EightBitEvidenceVerdict.CONFLICT
    if (androidProfile == null || descriptorLumaDepth == null || descriptorChromaDepth == null ||
        descriptorLumaDepth <= 0 || descriptorChromaDepth <= 0) return EightBitEvidenceVerdict.UNKNOWN
    if (androidProfile !in expectedAndroidProfiles) return EightBitEvidenceVerdict.MISMATCH
    if (descriptorLumaDepth != descriptorChromaDepth) return EightBitEvidenceVerdict.CONFLICT
    if (descriptorLumaDepth != 8) return EightBitEvidenceVerdict.MISMATCH
    if (requireHevcSps) {
        if (ffmpegProfileIdc == null || spsLumaDepth == null || spsChromaDepth == null) return EightBitEvidenceVerdict.UNKNOWN
        if (ffmpegProfileIdc != 1 || spsLumaDepth != 8 || spsChromaDepth != 8) return EightBitEvidenceVerdict.MISMATCH
        if (spsLumaDepth != descriptorLumaDepth || spsChromaDepth != descriptorChromaDepth) return EightBitEvidenceVerdict.CONFLICT
    }
    return EightBitEvidenceVerdict.VERIFIED
}
