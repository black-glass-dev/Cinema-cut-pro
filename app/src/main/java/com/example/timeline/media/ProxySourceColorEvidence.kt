package com.example.timeline.media

/** Track color evidence only; encoder profile/level is intentionally not part of source bit depth. */
data class ProxySourceColorEvidence(val bitDepth: Int?, val colorTransfer: Int?) {
    val isGreaterThan8Bit: Boolean? get() = bitDepth?.let { it > 8 }

    companion object {
        fun merge(
            projectBitDepth: Int?,
            extractedBitDepth: Int?,
            projectTransfer: Int?,
            extractedTransfer: Int?
        ) = ProxySourceColorEvidence(
            bitDepth = projectBitDepth?.takeIf { it > 0 } ?: extractedBitDepth?.takeIf { it > 0 },
            colorTransfer = projectTransfer?.takeIf { it > 0 } ?: extractedTransfer?.takeIf { it > 0 }
        )
    }
}

data class ProxySourceFormatEvidence(
    val width: Int?,
    val height: Int?,
    val bitDepth: Int?,
    val colorTransfer: Int?
)
