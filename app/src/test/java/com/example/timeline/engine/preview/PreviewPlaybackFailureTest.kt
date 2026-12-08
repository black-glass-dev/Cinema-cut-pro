package com.example.timeline.engine.preview

import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPlaybackFailureTest {
    @Test
    fun diagnosticReportIncludesFailureStageCauseChainAndOperationPosition() {
        val report = PreviewPlaybackFailure(
            engineType = PreviewEngineType.MEDIA3_FALLBACK,
            uriScheme = "content",
            uriAuthority = "media",
            mimeType = "video/mp4",
            errorCode = 1000,
            message = "Unexpected runtime error",
            failureStage = "seek",
            causeChain = "java.lang.NoSuchElementException: empty queue",
            diagnosticStackTrace = "at example.Player.seek(Player.kt:1)",
            operationPositionMs = 1234,
            sourceKind = "proxy"
        ).toDiagnosticReport()
        assertTrue(report.contains("Stage: seek"))
        assertTrue(report.contains("NoSuchElementException"))
        assertTrue(report.contains("positionMs: 1234"))
        assertTrue(report.contains("source: proxy"))
        assertTrue(report.contains("Stack trace:"))
        assertTrue(!report.contains("/storage/"))
    }

    @Test
    fun frameProcessorFailuresAreNotClassifiedAsInvalidMedia() {
        val failure = PreviewPlaybackFailure(
            engineType = PreviewEngineType.MEDIA3_FALLBACK,
            uriScheme = "file",
            uriAuthority = null,
            mimeType = "video/mp4",
            errorCode = 4003,
            message = "Playback failed",
            causeType = "VideoFrameProcessingException",
            causeMessage = "Error adjusting video frame"
        )

        assertTrue(failure.isVideoEffectFailure)
    }

    @Test
    fun replayableCacheRedrawFailureIsClassifiedAsPreviewEffectFailure() {
        val failure = PreviewPlaybackFailure(
            engineType = PreviewEngineType.MEDIA3_FALLBACK,
            uriScheme = "file",
            uriAuthority = null,
            mimeType = "video/mp4",
            errorCode = 1000,
            message = "Unexpected runtime error",
            causeType = "UnsupportedOperationException",
            causeMessage = "Replaying when enableReplayableCache is set to false"
        )

        assertTrue(failure.isVideoEffectFailure)
    }

    @Test
    fun replayableCacheFailureFallsBackOutOfMedia3ExactlyOnceWhenEnabled() {
        val failure = PreviewPlaybackFailure(
            engineType = PreviewEngineType.MEDIA3_FALLBACK,
            uriScheme = "file",
            uriAuthority = null,
            mimeType = "video/mp4",
            errorCode = 1000,
            message = "Unexpected runtime error",
            causeType = "UnsupportedOperationException",
            causeMessage = "Replaying when enableReplayableCache is set to false"
        )

        assertTrue(
            shouldFallbackFromMedia3EffectFailure(
                PreviewEngineType.MEDIA3_FALLBACK,
                failure,
                autoFallbackEnabled = true,
                fallbackAlreadyAttempted = false
            )
        )
        assertTrue(
            !shouldFallbackFromMedia3EffectFailure(
                PreviewEngineType.MEDIA3_FALLBACK,
                failure,
                autoFallbackEnabled = true,
                fallbackAlreadyAttempted = true
            )
        )
        assertTrue(
            !shouldFallbackFromMedia3EffectFailure(
                PreviewEngineType.MEDIA3_FALLBACK,
                failure,
                autoFallbackEnabled = false,
                fallbackAlreadyAttempted = false
            )
        )
    }

    @Test
    fun decoderFailuresAreNotClassifiedAsVideoEffectFailures() {
        val failure = PreviewPlaybackFailure(
            engineType = PreviewEngineType.MEDIA3_FALLBACK,
            uriScheme = "file",
            uriAuthority = null,
            mimeType = "video/mp4",
            errorCode = 4003,
            message = "Decoder failed",
            causeType = "MediaCodecRenderer",
            causeMessage = "No suitable decoder was found"
        )

        assertTrue(!failure.isVideoEffectFailure)
        assertTrue(
            !shouldFallbackFromMedia3EffectFailure(
                PreviewEngineType.MEDIA3_FALLBACK,
                failure,
                autoFallbackEnabled = true,
                fallbackAlreadyAttempted = false
            )
        )
    }

    @Test
    fun userMessageIncludesMimeUriContextErrorCodeAndUnderlyingCause() {
        val failure = PreviewPlaybackFailure(
            engineType = PreviewEngineType.MEDIA3_FALLBACK,
            uriScheme = "content",
            uriAuthority = "com.android.providers.media.documents",
            mimeType = "video/mp4",
            errorCode = 3003,
            message = "Container is not supported by this extractor",
            causeType = "MediaCodecRenderer",
            causeMessage = "No suitable decoder was found",
            category = PreviewPlaybackFailureCategory.UNSUPPORTED_MEDIA,
            errorCodeName = "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"
        )

        val message = failure.toUserMessage()
        assertTrue(message.contains("does not support"))
        assertTrue(message.contains("video/mp4"))
        assertTrue(message.contains("content://com.android.providers.media.documents"))
        assertTrue(message.contains("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"))
        assertTrue(message.contains("No suitable decoder was found"))
    }
}
