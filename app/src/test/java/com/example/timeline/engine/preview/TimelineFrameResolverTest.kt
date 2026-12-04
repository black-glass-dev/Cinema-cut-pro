package com.example.timeline.engine.preview

import com.example.timeline.core.Rational
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.ProjectFrameRatePreset
import com.example.timeline.core.ProjectSettings
import com.example.timeline.core.TimelineFrameMath
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import com.example.timeline.core.renderDurationEndFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineFrameResolverTest {
    private fun projectWithOverlayOnly(): TimelineProject {
        val track = TimelineTrack(
            id = "overlay",
            name = "Video 1",
            type = TrackType.VIDEO,
            clips = listOf(TimelineClip("clip", "overlay", "asset", "video.mp4", 0L, 48L, 12L))
        )
        return TimelineProject(
            id = "project",
            settings = ProjectSettings(
                projectId = "project",
                projectName = "Test project",
                frameRate = ProjectFrameRatePreset.FPS_24
            ),
            tracks = listOf(track)
        )
    }

    @Test
    fun overlayOnlyProjectHasRenderDurationAndDrivesPreviewPlayback() {
        val project = projectWithOverlayOnly()

        assertEquals(60L, project.renderDurationEndFrame())
        assertEquals("clip", TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 20L)?.id)
        assertNull(TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 60L))
    }

    @Test
    fun emptyMainLayerUsesLowestVisibleLayerAsTransportDriver() {
        val root = TimelineTrack(
            id = "root",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true
        )
        val lower = TimelineTrack(
            id = "lower",
            name = "Video 1",
            type = TrackType.VIDEO,
            layerZOrder = 1,
            clips = listOf(TimelineClip("lower-clip", "lower", "asset-1", "one.mp4", 0L, 48L, 0L))
        )
        val upper = TimelineTrack(
            id = "upper",
            name = "Video 2",
            type = TrackType.VIDEO,
            layerZOrder = 2,
            clips = listOf(TimelineClip("upper-clip", "upper", "asset-2", "two.mp4", 0L, 48L, 0L))
        )
        val project = projectWithOverlayOnly().copy(tracks = listOf(root, lower, upper))

        assertEquals("lower-clip", TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 10L)?.id)
    }

    @Test
    fun visibleOverlayCanDrivePlaybackAcrossMainLayerGaps() {
        val main = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(
                TimelineClip("main-a", "main", "asset-a", "a.mp4", 0L, 10L, 0L),
                TimelineClip("main-b", "main", "asset-b", "b.mp4", 0L, 10L, 40L)
            )
        )
        val overlay = TimelineTrack(
            id = "overlay",
            name = "Video 1",
            type = TrackType.VIDEO,
            layerZOrder = 1,
            clips = listOf(TimelineClip("overlay-clip", "overlay", "asset-c", "c.mp4", 0L, 10L, 15L))
        )
        val project = projectWithOverlayOnly().copy(tracks = listOf(main, overlay))

        assertEquals("overlay-clip", TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 20L)?.id)
    }

    @Test
    fun frameAndMicrosecondConversionsAreExactAtFractionalRates() {
        assertEquals(1_001_000L, TimelineFrameResolver.frameToMicroseconds(24L, Rational(24_000, 1_001)))
        assertEquals(24L, TimelineFrameResolver.microsecondsToFrames(1_001_000L, Rational(24_000, 1_001)))
        assertNull(TimelineFrameMath.framesFromMicroseconds(-1L, Rational(24, 1)))
    }

    @Test
    fun sourceFrameMappingRejectsOverflowInsteadOfWrapping() {
        val clip = TimelineClip(
            id = "clip",
            trackId = "track",
            mediaId = "asset",
            name = "clip",
            sourceIn = Long.MAX_VALUE,
            sourceOut = Long.MAX_VALUE,
            timelineStart = 0L
        )

        assertNull(TimelineFrameResolver.resolveSourceFrame(Long.MAX_VALUE, clip))
    }
}
