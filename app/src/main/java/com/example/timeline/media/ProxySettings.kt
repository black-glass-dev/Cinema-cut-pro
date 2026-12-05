package com.example.timeline.media

data class ProxySettings(
    val sourceWidth: Int = 1920,
    val sourceHeight: Int = 1080,
    val maxDimension: Int = 1280,
    val videoBitrate: Int = 5_000_000,
    val audioBitrate: Int = 128_000,
    val videoMimeType: String = "video/avc", // H.264
    val audioMimeType: String? = null, // Don't force transcode
    val sourceIsHdr: Boolean = false,
    val forceSdr: Boolean = true // Convert detected HDR input to SDR for proxy
) {
    val shouldToneMapHdrToSdr: Boolean
        get() = forceSdr && sourceIsHdr
}

fun proxyDimensionsFor(sourceWidth: Int, sourceHeight: Int, maxDimension: Int): Pair<Int, Int> {
    if (sourceWidth <= 0 || sourceHeight <= 0) return sourceWidth to sourceHeight
    val maxSide = maxDimension.coerceIn(240, 3840)
    if (sourceWidth <= maxSide && sourceHeight <= maxSide) return sourceWidth to sourceHeight
    return if (sourceWidth >= sourceHeight) {
        val scaledHeight = (sourceHeight.toFloat() / sourceWidth * maxSide).toInt()
            .let { if (it % 2 == 0) it else it - 1 }
            .coerceAtLeast(2)
        maxSide to scaledHeight
    } else {
        val scaledWidth = (sourceWidth.toFloat() / sourceHeight * maxSide).toInt()
            .let { if (it % 2 == 0) it else it - 1 }
            .coerceAtLeast(2)
        scaledWidth to maxSide
    }
}
