package com.example.timeline.media

import kotlinx.serialization.Serializable

@Serializable
data class VideoStreamInfo(
    val codecName: String,
    val codecMime: String,
    val codecProfile: Int?,
    val codecLevel: Int?,
    val width: Int,
    val height: Int,
    val frameRate: FrameRate?,
    val bitDepth: Int?,
    val chromaSubsampling: String?,
    val colorStandard: Int?,
    val colorTransfer: Int?,
    val colorRange: Int?,
    val hdrStaticMetadata: ByteArray? = null,
    val hdrDynamicMetadata: ByteArray? = null,
    val isHdr: Boolean,
    val isLog: Boolean,
    val detectedLogProfile: String?,
    val hardwareDecodeSupported: Boolean,
    val softwareDecodeSupported: Boolean,
    val requiresProxy: Boolean,
    val requiresTranscode: Boolean,
    val decoderSupportUnknown: Boolean = false,
    val detectionConfidence: String? = null,
    val detectionEvidence: String? = null,
    val requiresInputLut: Boolean = false,
    /** True only when the analyzer has exact CICP BT.709 transfer evidence, not generic Android SDR_VIDEO. */
    val exactCicp709: Boolean = false,
    /** Ordinal among video streams in MediaExtractor order, used to match native FFmpeg evidence. */
    val sourceVideoOrdinal: Int = 0,
    val nativeColorPrimariesCicp: Int? = null,
    val nativeColorTransferCicp: Int? = null,
    val nativeColorMatrixCicp: Int? = null,
    val nativeColorRange: Int? = null,
    val nativeStreamIndex: Int? = null,
    val colorEvidenceProvenance: String? = null,
    val colorEvidenceConflict: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as VideoStreamInfo

        if (codecName != other.codecName) return false
        if (codecMime != other.codecMime) return false
        if (width != other.width) return false
        if (height != other.height) return false
        if (hardwareDecodeSupported != other.hardwareDecodeSupported) return false
        if (softwareDecodeSupported != other.softwareDecodeSupported) return false
        if (requiresProxy != other.requiresProxy) return false
        if (requiresTranscode != other.requiresTranscode) return false
        if (decoderSupportUnknown != other.decoderSupportUnknown) return false

        return true
    }

    override fun hashCode(): Int {
        var result = codecName.hashCode()
        result = 31 * result + codecMime.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + hardwareDecodeSupported.hashCode()
        result = 31 * result + softwareDecodeSupported.hashCode()
        result = 31 * result + requiresProxy.hashCode()
        result = 31 * result + requiresTranscode.hashCode()
        result = 31 * result + decoderSupportUnknown.hashCode()
        return result
    }
}
