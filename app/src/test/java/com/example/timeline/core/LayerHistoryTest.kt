package com.example.timeline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerHistoryTest {
    private fun baseProject() = TimelineProject(
        id = "layer-history-project",
        settings = ProjectSettings(projectId = "layer-history-project", projectName = "Layer history"),
        tracks = listOf(
            TimelineTrack(id = "main", name = "Main Layer", type = TrackType.VIDEO, isMainLayer = true),
            TimelineTrack(id = "layer-a", name = "Layer 1", type = TrackType.VIDEO, layerZOrder = 1),
            TimelineTrack(id = "layer-b", name = "Layer 2", type = TrackType.VIDEO, layerZOrder = 2)
        )
    )

    @Test
    fun layerSettingsPinAndZOrderSnapshotsUndoAndRedoAsOneHistoryStep() {
        val before = baseProject()
        val after = before.copy(
            settings = before.settings.copy(layerSystemMode = LayerSystemMode.NODE_VIDEO),
            tracks = listOf(
                before.tracks[0],
                before.tracks[2].copy(layerZOrder = 1, isLayerPinned = true),
                before.tracks[1].copy(layerZOrder = 2)
            )
        )
        val history = TimelineHistoryManager()
        history.pushCommand(SnapshotCommand("Reorder and pin layer", before, after))

        assertTrue(history.canUndo)
        val undone = history.undo(after)
        assertTrue(undone.isSuccess)
        assertEquals(before, undone.project)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        val redone = history.redo(undone.project)
        assertTrue(redone.isSuccess)
        assertEquals(after, redone.project)
        assertTrue(history.canUndo)
    }

    @Test
    fun movingOverlayIntoMainCanBeUndoneAndRedoneWithoutLosingTrackMetadata() {
        val mainClip = TimelineClip(
            id = "main-clip", trackId = "main", mediaId = "main-media", name = "main.mp4",
            sourceIn = 0L, sourceOut = 100L, timelineStart = 0L
        )
        val overlayClip = TimelineClip(
            id = "overlay-clip", trackId = "layer-a", mediaId = "overlay-media", name = "overlay.mp4",
            sourceIn = 0L, sourceOut = 20L, timelineStart = 15L
        )
        val before = baseProject().copy(tracks = listOf(
            baseProject().tracks[0].copy(clips = listOf(mainClip)),
            baseProject().tracks[1].copy(clips = listOf(overlayClip)),
            baseProject().tracks[2]
        ))
        // The snapshot history contract is exercised without depending on JNI availability in JVM tests.
        val moved = before.copy(tracks = before.tracks.map { track ->
            when (track.id) {
                "main" -> track.copy(clips = track.clips + overlayClip.copy(trackId = "main", timelineStart = 100L))
                "layer-a" -> track.copy(clips = emptyList())
                else -> track
            }
        })
        val history = TimelineHistoryManager()
        history.pushCommand(SnapshotCommand("Move Clip to Main Layer", before, moved, listOf(overlayClip.id)))

        assertEquals(before, history.undo(moved).project)
        assertEquals(moved, history.redo(before).project)
    }
}
