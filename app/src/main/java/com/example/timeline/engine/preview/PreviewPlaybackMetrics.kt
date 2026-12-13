package com.example.timeline.engine.preview

import com.example.timeline.media.ProxyStatus
import com.example.model.adjustments.VideoAdjustmentParams

/** Playback diagnostics supplied by Media3's renderer analytics callbacks. */
data class PreviewPlaybackMetrics(
    val videoDecoderName: String? = null,
    val decoderInitializationDurationMs: Long? = null,
    val droppedVideoFrames: Long = 0L,
    /** Dropped frames reported in the most recent Media3 analytics window. */
    val droppedFramesInLastReport: Long = 0L,
    val droppedFrameReportWindowMs: Long = 0L,
    val averageVideoFrameProcessingOffsetMs: Float? = null,
    val processedVideoFrameSamples: Long = 0L,
    val lateFrameProcessingWindows: Long = 0L,
    /** Cumulative project-grade snapshots received by this active preview engine. */
    val gradeParameterUpdates: Long = 0L,
    /** Identical snapshots ignored before touching uniforms or scheduling a paused redraw. */
    val redundantGradeUpdatesSuppressed: Long = 0L,
    /** Explicit position seeks issued by preview; paused grade redraws are not seeks. */
    val previewSeeks: Long = 0L,
    /** REDRAW marker requests sent to Media3 for the held paused frame. */
    val pausedGradeRedrawRequests: Long = 0L,
    /** Media item prepare calls issued by preview. */
    val previewPrepares: Long = 0L,
    /** First-frame callbacks observed since the current source was opened. */
    val firstFrameCallbacks: Long = 0L,
    /** Effect graph installations on this player instance. */
    val effectGraphInstalls: Long = 0L,
    /** PlayerView AndroidViews created and attached to the preview player. */
    val playerViewAttachments: Long = 0L,
    /** PlayerView AndroidViews released and detached from the preview player. */
    val playerViewReleases: Long = 0L
)

/**
 * Requests a proxy only after Media3 reports meaningful playback drops in proxy-first mode.
 * A ready proxy is already selected by [PreviewSourceResolver], and a failed proxy is left for
 * the user to retry rather than starting an automatic regeneration loop.
 */
internal fun shouldGenerateAdaptiveProxy(
    previewMode: PreviewMode,
    engineType: PreviewEngineType,
    isPlaying: Boolean,
    isProxySource: Boolean,
    proxyStatus: ProxyStatus,
    proxyPlaybackFailure: String?,
    metrics: PreviewPlaybackMetrics
): Boolean {
    if (previewMode != PreviewMode.SMOOTH_PLAYBACK) return false
    if (engineType != PreviewEngineType.MEDIA3_FALLBACK) return false
    if (!isPlaying || isProxySource || !proxyPlaybackFailure.isNullOrBlank()) return false
    if (proxyStatus == ProxyStatus.READY || proxyStatus == ProxyStatus.GENERATING) return false

    return metrics.droppedFrameReportWindowMs >= MIN_DROPPED_FRAME_WINDOW_MS &&
        metrics.droppedFramesInLastReport >= MIN_DROPPED_FRAMES_PER_WINDOW
}

/** True only for an identical full grade snapshot; changed uniforms must always reach the renderer. */
internal fun isRedundantPreviewGrade(previous: VideoAdjustmentParams, next: VideoAdjustmentParams): Boolean =
    previous == next

internal fun pausedGradeRefreshDelayMs(
    firstRefresh: Boolean,
    elapsedSincePreviousRefreshMs: Long,
    minimumIntervalMs: Long = 80L
): Long {
    if (firstRefresh) return 0L
    return (minimumIntervalMs - elapsedSincePreviousRefreshMs).coerceAtLeast(0L)
}

internal fun shouldSeekPreviewPosition(
    positionDeltaMs: Long,
    isPlaying: Boolean,
    forceSeek: Boolean
): Boolean {
    if (forceSeek) return true
    // While paused, retain frame-level scrub response without issuing seeks for sub-frame noise.
    val thresholdMs = if (isPlaying) 300L else 12L
    return positionDeltaMs > thresholdMs
}

private const val MIN_DROPPED_FRAME_WINDOW_MS = 500L
private const val MIN_DROPPED_FRAMES_PER_WINDOW = 5L
