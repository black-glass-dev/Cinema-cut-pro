package com.example.timeline.engine.preview

import com.example.timeline.media.PreviewStatus

/** A still poster is an error fallback, never the default just because proxy generation is pending/failed. */
internal fun shouldUseStillFrameFallback(
    isRawAsset: Boolean,
    playerReady: Boolean,
    previewStatus: PreviewStatus,
    playerError: String?,
    isVideoEffectFailure: Boolean
): Boolean = !isRawAsset && !playerReady && (
    previewStatus == PreviewStatus.DIRECT_FAILED_RUNTIME ||
        (!playerError.isNullOrBlank() && !isVideoEffectFailure)
    )
