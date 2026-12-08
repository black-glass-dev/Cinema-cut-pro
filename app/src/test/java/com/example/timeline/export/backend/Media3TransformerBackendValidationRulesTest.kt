package com.example.timeline.export.backend

import com.example.timeline.media.FrameRate
import com.example.timeline.core.transform.ClipTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Media3TransformerBackendValidationRulesTest {
    @Test
    fun exportTracksCanShareAnInputOnlyWhenTheirTimelineIntervalsDoNotOverlap() {
        assertTrue(trackIntervalsCanShareRenderInput(listOf(0L to 144L), listOf(144L to 288L)))
        assertTrue(trackIntervalsCanShareRenderInput(listOf(0L to 100L), listOf(120L to 200L)))
        assertFalse(trackIntervalsCanShareRenderInput(listOf(0L to 150L), listOf(144L to 288L)))
        assertFalse(trackIntervalsCanShareRenderInput(listOf(10L to 10L), listOf(20L to 40L)))
        assertFalse(trackIntervalsCanShareRenderInput(listOf(0L to 20L), listOf(0L to 20L)))
    }

    @Test
    fun coalescedVideoSequenceRetainsAudioOnlyFromItsOriginalBaseTrack() {
        assertFalse(shouldRemoveClipAudio(includeAudio = true, clipTrackIndex = 0, audioTrackIndex = 0, isImage = false))
        assertTrue(shouldRemoveClipAudio(includeAudio = true, clipTrackIndex = 1, audioTrackIndex = 0, isImage = false))
        assertTrue(shouldRemoveClipAudio(includeAudio = true, clipTrackIndex = 0, audioTrackIndex = 0, isImage = true))
        assertTrue(shouldRemoveClipAudio(includeAudio = false, clipTrackIndex = 0, audioTrackIndex = 0, isImage = false))
    }

    @Test
    fun staticScaleOpacityAndInFramePositionAreExportableButUnsupportedGeometryIsRejected() {
        assertTrue(isMedia3CompositorTransformSupported(ClipTransform.defaultTransform()))
        assertTrue(
            isMedia3CompositorTransformSupported(
                ClipTransform.defaultTransform().copy(
                    transformParams = ClipTransform.defaultTransform().transformParams.copy(
                        scaleX = 0.62f,
                        scaleY = 0.62f,
                        opacity = 0.8f
                    )
                )
            )
        )
        assertTrue(
            isMedia3CompositorTransformSupported(
                ClipTransform.defaultTransform().copy(
                    transformParams = ClipTransform.defaultTransform().transformParams.copy(positionX = 12f)
                )
            )
        )
        assertFalse(
            isMedia3CompositorTransformSupported(
                ClipTransform.defaultTransform().copy(
                    transformParams = ClipTransform.defaultTransform().transformParams.copy(positionX = 1_000f)
                )
            )
        )
    }

    @Test
    fun staticRotationFlipAndCustomAnchorAreExportableButUnimplementedEditsRemainBlocked() {
        val base = ClipTransform.defaultTransform()
        assertTrue(
            isMedia3CompositorTransformSupported(
                base.copy(transformParams = base.transformParams.copy(
                    rotationDegrees = 43f,
                    flipHorizontal = true,
                    flipVertical = true,
                    anchorX = 0.2f,
                    anchorY = 0.75f
                ))
            )
        )
        assertFalse(isMedia3CompositorTransformSupported(base.copy(cropParams =
            com.example.timeline.core.transform.CropParams(cropLeft = 0.1f)
        )))
        assertFalse(isMedia3CompositorTransformSupported(base.copy(blendMode =
            com.example.timeline.core.transform.BlendMode.MULTIPLY
        )))
        assertFalse(isMedia3CompositorTransformSupported(base.addRotationKeyframe(0L, 20f)))
    }

    @Test
    fun extremePositiveImageScalesRemainExportable() {
        val base = ClipTransform.defaultTransform()
        assertTrue(
            isMedia3CompositorTransformSupported(
                base.copy(transformParams = base.transformParams.copy(scaleX = 0.00001f, scaleY = 0.00001f))
            )
        )
        assertTrue(
            isMedia3CompositorTransformSupported(
                base.copy(transformParams = base.transformParams.copy(scaleX = 100_000f, scaleY = 100_000f))
            )
        )
    }

    @Test
    fun resolutionLimitPreservesPortraitAndLandscapeOrientations() {
        assertTrue(isWithinMedia3ResolutionLimit(1920, 1080, 3840, 2160))
        assertTrue(isWithinMedia3ResolutionLimit(1080, 1920, 3840, 2160))
        assertTrue(isWithinMedia3ResolutionLimit(3840, 2160, 3840, 2160))
        assertTrue(isWithinMedia3ResolutionLimit(2160, 3840, 3840, 2160))
    }

    @Test
    fun mcrawIntermediateDimensionsHonorRotationScaleAndEvenEncoderSizes() {
        assertEquals(McrawRenderSize(1440, 1920), mcrawRenderSize(4000, 3000, 90, 1920))
        assertEquals(McrawRenderSize(1920, 1080), mcrawRenderSize(1920, 1080, 0, 3840))
        assertEquals(null, mcrawRenderSize(4000, 3000, 45, 1920))
        assertEquals(null, mcrawRenderSize(1, 1080, 0, 1920))
    }

    @Test
    fun mcrawClipTimesMapToSourceFramesUsingTheSourceRate() {
        assertEquals(
            SourceFrameRange(startFrame = 30L, endFrameExclusive = 60L),
            mcrawFrameRangeForTimeUs(1_000_000L, 2_000_000L, FrameRate(30, 1))
        )
        assertEquals(
            SourceFrameRange(startFrame = 1L, endFrameExclusive = 2L),
            mcrawFrameRangeForTimeUs(40_000L, 50_000L, FrameRate(30, 1))
        )
        assertEquals(
            SourceFrameRange(startFrame = 2_400L, endFrameExclusive = 2_402L),
            mcrawFrameRangeForTimeUs(100_100_000L, 100_150_000L, FrameRate(24_000, 1_001))
        )
    }

    @Test
    fun mcrawClipTimeMappingRejectsInvalidOrOverflowingRanges() {
        assertEquals(null, mcrawFrameRangeForTimeUs(-1L, 10L, FrameRate(30, 1)))
        assertEquals(null, mcrawFrameRangeForTimeUs(10L, 10L, FrameRate(30, 1)))
        assertEquals(null, mcrawFrameRangeForTimeUs(0L, 100L, FrameRate(30, 0)))
        assertEquals(null, mcrawFrameRangeForTimeUs(0L, Long.MAX_VALUE, FrameRate(Int.MAX_VALUE, 1)))
    }

    @Test
    fun resolutionLimitRejectsOversizedOrInvalidDimensions() {
        assertFalse(isWithinMedia3ResolutionLimit(4096, 2160, 3840, 2160))
        assertFalse(isWithinMedia3ResolutionLimit(2160, 4096, 3840, 2160))
        assertFalse(isWithinMedia3ResolutionLimit(3000, 3000, 3840, 2160))
        assertFalse(isWithinMedia3ResolutionLimit(0, 1080, 3840, 2160))
    }
}
