package com.example.timeline.engine.preview

import com.example.timeline.media.PreviewStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPosterPolicyTest {
    @Test
    fun proxyRequiredOrUnsupportedMetadataStillAttemptsMainVideoPlayback() {
        assertFalse(
            shouldUseStillFrameFallback(
                isRawAsset = false,
                playerReady = false,
                previewStatus = PreviewStatus.PROXY_REQUIRED,
                playerError = null,
                isVideoEffectFailure = false
            )
        )
        assertFalse(
            shouldUseStillFrameFallback(
                isRawAsset = false,
                playerReady = false,
                previewStatus = PreviewStatus.UNSUPPORTED,
                playerError = null,
                isVideoEffectFailure = false
            )
        )
    }

    @Test
    fun posterIsReservedForObservedDirectPlaybackFailures() {
        assertTrue(
            shouldUseStillFrameFallback(
                isRawAsset = false,
                playerReady = false,
                previewStatus = PreviewStatus.DIRECT_FAILED_RUNTIME,
                playerError = null,
                isVideoEffectFailure = false
            )
        )
        assertTrue(
            shouldUseStillFrameFallback(
                isRawAsset = false,
                playerReady = false,
                previewStatus = PreviewStatus.NOT_TESTED,
                playerError = "decoder unavailable",
                isVideoEffectFailure = false
            )
        )
    }

    @Test
    fun rawAndVideoEffectFailuresDoNotUseThePosterFallback() {
        assertFalse(
            shouldUseStillFrameFallback(
                isRawAsset = true,
                playerReady = false,
                previewStatus = PreviewStatus.DIRECT_FAILED_RUNTIME,
                playerError = "decoder unavailable",
                isVideoEffectFailure = false
            )
        )
        assertFalse(
            shouldUseStillFrameFallback(
                isRawAsset = false,
                playerReady = false,
                previewStatus = PreviewStatus.NOT_TESTED,
                playerError = "effect graph failure",
                isVideoEffectFailure = true
            )
        )
    }
}
