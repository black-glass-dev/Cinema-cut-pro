package com.example.timeline.engine.preview

data class PreviewEngineSettings(
    val selectedEngine: PreviewEngineType = PreviewEngineType.AUTO,
    val qualityMode: PreviewQualityMode = PreviewQualityMode.AUTO,
    val previewMode: PreviewMode = PreviewMode.SMOOTH_PLAYBACK,
    val previewResolution: PreviewResolution = PreviewResolution.P720,
    val showDebugOverlay: Boolean = false,
    val showEngineBadge: Boolean = true,
    val autoFallbackOnFailure: Boolean = true,
    val autoGenerateProxy: Boolean = true
)

enum class PreviewResolution(val displayName: String, val proxyMaxDimension: Int?) {
    P360("360p · low load", 640),
    P540("540p · balanced", 960),
    P720("720p · recommended", 1280),
    ORIGINAL("Original resolution", null)
}

enum class PreviewMode(val displayName: String) {
    SMOOTH_PLAYBACK("Smooth Playback"),
    COLOR_ACCURATE("Color Accurate Preview"),
    GRADED_STILL("Graded Still Preview"),
    PROXY_PREVIEW("Proxy Preview")
}
