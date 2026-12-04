package com.example.timeline.engine.preview

import com.example.timeline.core.ProjectSettings
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackBoundaryPolicyTest {
    private fun clip(id: String, start: Long) = TimelineClip(
        id = id,
        trackId = "video",
        mediaId = "asset-$id",
        name = "$id.mp4",
        sourceIn = 0L,
        sourceOut = 20L,
        timelineStart = start
    )

    private fun project(vararg clips: TimelineClip) = TimelineProject(
        id = "project",
        settings = ProjectSettings(projectId = "project", projectName = "Boundary test"),
        tracks = listOf(TimelineTrack(id = "video", name = "Video", type = TrackType.VIDEO, clips = clips.toList()))
    )

    @Test
    fun gapBeforeNextClipKeepsPlaybackMovingThroughAnEmptyRange() {
        val first = clip("first", start = 0L)
        val next = clip("next", start = 35L)
        val decision = playbackBoundaryDecision(project(first, next), first)

        assertEquals(PlaybackBoundaryDecision.PlayThroughGap(gapStartFrame = 20L, nextClip = next), decision)
    }

    @Test
    fun finalClipStopsOnItsLastFrameInsteadOfWrappingOrReplaying() {
        val finalClip = clip("final", start = 40L)
        val decision = playbackBoundaryDecision(project(finalClip), finalClip)

        assertEquals(PlaybackBoundaryDecision.StopAtLastFrame(frame = 59L), decision)
    }

    @Test
    fun overlayLayersComposeAboveMainButDoNotExtendPlaybackDuration() {
        val main = clip("main", 0L).copy(sourceOut = 30L, trackId = "main")
        val overlay = clip("overlay", 10L).copy(sourceOut = 40L, trackId = "overlay")
        val project = TimelineProject(
            id = "project",
            settings = ProjectSettings(projectId = "project", projectName = "Layer preview"),
            tracks = listOf(
                TimelineTrack(id = "main", name = "Main Layer", type = TrackType.VIDEO, isMainLayer = true, clips = listOf(main)),
                TimelineTrack(id = "overlay", name = "Layer 1", type = TrackType.VIDEO, layerZOrder = 1, clips = listOf(overlay))
            )
        )

        assertEquals(main.id, TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 20L)?.id)
        assertEquals(
            listOf(main.id, overlay.id),
            TimelineFrameResolver.getVisibleVideoLayersAtFrame(project, 20L).map { it.first.id }
        )
        assertNull(TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 35L))
        assertTrue(TimelineFrameResolver.getVisibleVideoLayersAtFrame(project, 35L).isEmpty())
    }

    @Test
    fun emptyMainLayerTraversesNodeVideoRowsAndPlaysThroughTheirGaps() {
        val first = clip("layer-first", 0L).copy(trackId = "layer-1", sourceOut = 10L)
        val next = clip("layer-next", 15L).copy(trackId = "layer-2", sourceOut = 10L)
        val project = TimelineProject(
            id = "node-project",
            settings = ProjectSettings(projectId = "node-project", projectName = "Node Video"),
            tracks = listOf(
                TimelineTrack(
                    id = "root",
                    name = "Main Layer",
                    type = TrackType.VIDEO,
                    isMainLayer = true,
                    clips = emptyList()
                ),
                TimelineTrack(
                    id = "layer-1",
                    name = "Video 1",
                    type = TrackType.VIDEO,
                    layerZOrder = 1,
                    clips = listOf(first)
                ),
                TimelineTrack(
                    id = "layer-2",
                    name = "Video 2",
                    type = TrackType.VIDEO,
                    layerZOrder = 2,
                    clips = listOf(next)
                )
            )
        )

        assertEquals(first.id, TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, 5L)?.id)
        assertEquals(
            PlaybackBoundaryDecision.PlayThroughGap(gapStartFrame = 10L, nextClip = next),
            playbackBoundaryDecision(project, first)
        )
    }

    @Test
    fun sequentialClipBoundaryAdvancesToTheNextTimelineClip() {
        val first = clip("first", start = 0L)
        val second = clip("second", start = first.timelineEnd)
        val decision = playbackBoundaryDecision(project(first, second), first)

        assertTrue(decision is PlaybackBoundaryDecision.AdvanceToNextClip)
        assertEquals(20L, (decision as PlaybackBoundaryDecision.AdvanceToNextClip).frame)
        assertEquals(second.id, decision.clip.id)
    }
}
