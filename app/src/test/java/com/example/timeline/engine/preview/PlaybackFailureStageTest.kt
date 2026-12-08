package com.example.timeline.engine.preview

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackFailureStageTest {
    @Test
    fun media3SurfaceDetachTimeoutIsNotMisreportedAsSourceOpen() {
        val stage = inferPlaybackFailureStage(
            causeChain = "androidx.media3.exoplayer.ExoTimeoutException: Detaching surface timed out.",
            stackTrace = "at androidx.media3.exoplayer.ExoPlayerImpl.setVideoOutputInternal\nat android.view.TextureView.onDetachedFromWindowInternal",
            operation = "source open",
            playbackEnded = false,
            buffering = false
        )
        assertEquals("surface detach / output handoff", stage)
    }

    @Test
    fun missingEvidenceRemainsUnknownInsteadOfGuessing() {
        assertEquals(
            "unknown playback stage",
            inferPlaybackFailureStage("", "", "idle", playbackEnded = false, buffering = false)
        )
    }
}
