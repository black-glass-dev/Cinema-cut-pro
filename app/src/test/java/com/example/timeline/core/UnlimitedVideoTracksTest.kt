package com.example.timeline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlimitedVideoTracksTest {
    @Test
    fun addTrackHasNoSmallFixedVideoLayerLimit() {
        var project = TimelineProject(
            settings = ProjectSettings(projectId = "project", projectName = "layers")
        )

        repeat(128) { index ->
            val result = CoreTimelineEngine.addTrack(
                project,
                TimelineTrack(
                    id = "layer-$index",
                    name = "Layer ${index + 1}",
                    type = TrackType.VIDEO,
                    layerZOrder = index + 1
                )
            )
            assertTrue("layer ${index + 1} should be accepted", result.isSuccess)
            project = result.project
        }

        assertEquals(128, project.tracks.size)
    }
}
