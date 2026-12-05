package com.example.timeline.engine.edit

import com.example.timeline.core.CoreV2EditKind
import com.example.timeline.core.ProjectFrameRatePreset
import com.example.timeline.core.ProjectSettings
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import com.example.timeline.core.mainLayerEndFrame
import com.example.timeline.media.FrameRate
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAssetType
import com.example.timeline.media.MediaMetadata
import com.example.timeline.media.VideoStreamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddToTimelineControllerTest {
    private fun project(tracks: List<TimelineTrack> = emptyList()) = TimelineProject(
        id = "project",
        settings = ProjectSettings(
            projectId = "project",
            projectName = "Test project",
            frameRate = ProjectFrameRatePreset.FPS_24
        ),
        tracks = tracks
    )

    private fun videoAsset() = MediaAsset(
        projectId = "project",
        displayName = "test.mp4",
        originalUriString = "file:///test.mp4",
        persistedUriPermission = true,
        mimeType = "video/mp4",
        fileSizeBytes = 0L,
        importedAt = 0L,
        modifiedAt = 0L,
        assetType = MediaAssetType.VIDEO,
        metadata = MediaMetadata(
            durationUs = 18_300_000L,
            durationFramesInSourceRate = 439L,
            containerFormat = "mp4",
            bitrate = 0L,
            width = 1920,
            height = 1080,
            rotationDegrees = 0,
            pixelAspectRatio = 1f,
            videoStreams = emptyList<VideoStreamInfo>(),
            audioStreams = emptyList(),
            hasVideo = true,
            hasAudio = false,
            isVariableFrameRate = false,
            estimatedFrameRate = FrameRate.FPS_24,
            exactFrameRate = FrameRate.FPS_24,
            timecodeStart = null,
            creationTime = null
        )
    )

    private fun plan(
        project: TimelineProject = project(),
        asset: MediaAsset = videoAsset(),
        playheadFrame: Long = 0L
    ) = requireNotNull(
        AddToTimelineController.createClipInsertionPlan(project, asset, playheadFrame)
    )

    @Test
    fun motionCamRawAssetWithCustomMimeCreatesVideoInsertRequest() {
        val mcrawAsset = videoAsset().copy(
            displayName = "Video 1",
            mimeType = com.example.timeline.media.MotionCamRawFormat.MIME_TYPE,
            assetType = MediaAssetType.VIDEO,
            metadata = videoAsset().metadata.copy(hasVideo = true, hasAudio = true)
        )
        val insertion = plan(asset = mcrawAsset, playheadFrame = 20L)

        assertEquals(TrackType.VIDEO, insertion.baseProject.tracks.single().type)
        assertEquals(mcrawAsset.assetId, insertion.clip.mediaId)
        assertEquals(0L, insertion.clip.timelineStart)
        assertEquals(CoreV2EditKind.INSERT, insertion.command.kind)
        assertTrue(insertion.baseProject.tracks.single().clips.isEmpty())
    }

    @Test
    fun layerInsertionStartsAsCenteredPictureInPictureWhileMainImportKeepsFullFrame() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(
                TimelineClip(
                    id = "base",
                    trackId = "main",
                    mediaId = "base-media",
                    name = "base.mp4",
                    sourceIn = 0L,
                    sourceOut = 200L,
                    timelineStart = 0L
                )
            )
        )
        val projectWithMain = project(listOf(mainTrack))
        val overlay = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = projectWithMain,
                mediaAsset = videoAsset(),
                playheadFrame = 24L,
                mode = "layer"
            )
        ).clip
        val mainInsert = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(),
                mediaAsset = videoAsset(),
                playheadFrame = 0L,
                mode = "main"
            )
        ).clip
        val imageAsset = videoAsset().copy(
            mimeType = "image/png",
            assetType = MediaAssetType.IMAGE,
            metadata = videoAsset().metadata.copy(durationUs = 5_000_000L, hasVideo = false)
        )
        val imageOverlay = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = projectWithMain,
                mediaAsset = imageAsset,
                playheadFrame = 24L,
                mode = "layer"
            )
        ).clip

        assertEquals(0.62f, overlay.transform.scaleX, 0f)
        assertEquals(0.62f, overlay.transform.scaleY, 0f)
        assertEquals(0.62f, imageOverlay.transform.scaleX, 0f)
        assertEquals(0.62f, imageOverlay.transform.scaleY, 0f)
        assertEquals(1f, mainInsert.transform.scaleX, 0f)
        assertEquals(1f, mainInsert.transform.scaleY, 0f)
    }

    @Test
    fun insertedClipUsesOriginalFilenameWhenAssetHasUiNumberingName() {
        val asset = videoAsset().copy(
            displayName = "Video 1",
            metadata = videoAsset().metadata.copy(originalFilename = "holiday-original.mp4")
        )

        assertEquals("holiday-original.mp4", plan(asset = asset).clip.name)
    }

    @Test
    fun firstImportedVideoStartsAtFrameZeroEvenWhenPlayheadIsNotAtZero() {
        assertEquals(0L, plan(playheadFrame = 16L).clip.timelineStart)
    }

    @Test
    fun firstImportedVideoStartsAtFrameZeroWhenProjectAlreadyHasAudio() {
        val audioTrack = TimelineTrack(
            id = "audio-track",
            name = "Audio 1",
            type = TrackType.AUDIO,
            clips = listOf(
                TimelineClip(
                    id = "audio-bed",
                    trackId = "audio-track",
                    mediaId = "audio-media",
                    name = "music.wav",
                    sourceIn = 0L,
                    sourceOut = 200L,
                    timelineStart = 0L
                )
            )
        )
        assertEquals(0L, plan(project = project(listOf(audioTrack)), playheadFrame = 72L).clip.timelineStart)
    }

    @Test
    fun firstEnabledVideoUsesANewEmptyTrackWhenExistingVideoItemsAreDisabled() {
        val disabledVideoTrack = TimelineTrack(
            id = "disabled-track",
            name = "Video 1",
            type = TrackType.VIDEO,
            clips = listOf(
                TimelineClip(
                    id = "disabled-clip",
                    trackId = "disabled-track",
                    mediaId = "old-media",
                    name = "disabled.mp4",
                    sourceIn = 0L,
                    sourceOut = 80L,
                    timelineStart = 0L,
                    isEnabled = false
                )
            )
        )
        val insertion = plan(project = project(listOf(disabledVideoTrack)), playheadFrame = 72L)

        assertEquals(0L, insertion.clip.timelineStart)
        assertTrue(insertion.clip.trackId != disabledVideoTrack.id)
        assertEquals(2, insertion.baseProject.tracks.size)
        assertEquals("disabled-clip", insertion.baseProject.tracks.first().clips.single().id)
        assertTrue(insertion.baseProject.tracks.last().clips.isEmpty())
    }

    @Test
    fun laterImportedVideoUsesPlayheadWhenThereIsNoCollision() {
        val videoTrack = TimelineTrack(
            id = "video-track",
            name = "Video 1",
            type = TrackType.VIDEO,
            clips = listOf(
                TimelineClip(
                    id = "existing",
                    trackId = "video-track",
                    mediaId = "existing-media",
                    name = "existing.mp4",
                    sourceIn = 0L,
                    sourceOut = 100L,
                    timelineStart = 0L
                )
            )
        )
        val insertion = plan(project = project(listOf(videoTrack)), playheadFrame = 120L)
        assertEquals(120L, insertion.clip.timelineStart)
    }

    @Test
    fun layerModeCreatesSeparateOverlayAtPlayheadWithoutMovingExistingClips() {
        val existingTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(
                TimelineClip(
                    id = "main-clip",
                    trackId = "main",
                    mediaId = "main-media",
                    name = "main.mp4",
                    sourceIn = 0L,
                    sourceOut = 100L,
                    timelineStart = 0L
                )
            )
        )
        val layerPlan = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(existingTrack)),
                mediaAsset = videoAsset(),
                playheadFrame = 25L,
                mode = "layer"
            )
        )

        assertEquals(25L, layerPlan.clip.timelineStart)
        assertTrue(layerPlan.clip.trackId != existingTrack.id)
        assertEquals(2, layerPlan.baseProject.tracks.size)
        assertTrue(layerPlan.baseProject.tracks.first().clips.single().timelineStart == 0L)
    }

    @Test
    fun layerModeReusesAnEmptyOverlayRowInsteadOfAllocatingAnotherTrack() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(
                TimelineClip("main-clip", "main", "main-media", "main.mp4", 0L, 100L, 0L)
            )
        )
        val emptyOverlay = TimelineTrack(
            id = "empty-overlay",
            name = "Video 1",
            type = TrackType.VIDEO,
            layerZOrder = 1,
            clips = emptyList()
        )
        val insertion = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(mainTrack, emptyOverlay)),
                mediaAsset = videoAsset(),
                playheadFrame = 25L,
                mode = "layer"
            )
        )

        assertEquals("empty-overlay", insertion.clip.trackId)
        assertEquals(2, insertion.baseProject.tracks.size)
    }

    @Test
    fun firstOverlayIsNumberedVideoOneRatherThanCountingMainLayer() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(
                TimelineClip("main-clip", "main", "main-media", "main.mp4", 0L, 100L, 0L)
            )
        )
        val insertion = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(mainTrack)),
                mediaAsset = videoAsset(),
                playheadFrame = 25L,
                mode = "layer"
            )
        )

        assertEquals("Video 1", insertion.baseProject.tracks.last().name)
    }

    @Test
    fun newLayerUsesTheLowestUnusedVideoNumberWhenThereIsANumberingGap() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true
        )
        val existing = TimelineTrack(
            id = "video-2",
            name = "Video 2",
            type = TrackType.VIDEO,
            layerZOrder = 2,
            clips = listOf(TimelineClip("existing-clip", "video-2", "old", "old.mp4", 0L, 100L, 0L))
        )
        val insertion = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(mainTrack, existing)),
                mediaAsset = videoAsset(),
                playheadFrame = 100L,
                mode = "layer"
            )
        )

        assertEquals("Video 1", insertion.baseProject.tracks.last().name)
    }

    @Test
    fun nodeVideoSecondLayerKeepsSequentialNumberingWithoutAnExplicitMainLayer() {
        val firstLayer = TimelineTrack(
            id = "video-1",
            name = "Video 1",
            type = TrackType.VIDEO,
            clips = listOf(
                TimelineClip("first-clip", "video-1", "first-media", "first.mp4", 0L, 100L, 0L)
            )
        )
        val insertion = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(firstLayer)),
                mediaAsset = videoAsset(),
                playheadFrame = 100L,
                mode = "layer"
            )
        )

        assertEquals("Video 2", insertion.baseProject.tracks.last().name)
    }

    @Test
    fun mainLayerDefinesProjectDurationEvenWhenOverlayExtendsFurther() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(
                TimelineClip("main-clip", "main", "main-media", "main.mp4", 0L, 100L, 0L)
            )
        )
        val overlayTrack = TimelineTrack(
            id = "overlay",
            name = "Layer 1",
            type = TrackType.VIDEO,
            clips = listOf(
                TimelineClip("overlay-clip", "overlay", "overlay-media", "overlay.mp4", 0L, 200L, 50L)
            )
        )

        assertEquals(100L, project(listOf(mainTrack, overlayTrack)).mainLayerEndFrame())
    }

    @Test
    fun unknownDurationRejectsInsteadOfInventingAPlaceholder() {
        val unknownDurationAsset = videoAsset().copy(
            metadata = videoAsset().metadata.copy(
                durationUs = 0L,
                durationFramesInSourceRate = 0L,
                exactFrameRate = null,
                estimatedFrameRate = null
            )
        )
        assertNull(AddToTimelineController.createClipInsertionPlan(project(), unknownDurationAsset, 0L))
    }

    @Test
    fun easyWorkflowMainLayerImportTargetsMainAndAppendsAtItsEnd() {
        val existing = TimelineClip(
            id = "existing-main-clip",
            trackId = "main",
            mediaId = "existing-main-media",
            name = "existing.mp4",
            sourceIn = 0L,
            sourceOut = 120L,
            timelineStart = 0L
        )
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true,
            clips = listOf(existing)
        )
        val insertion = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(mainTrack)),
                mediaAsset = videoAsset(),
                playheadFrame = existing.timelineEnd,
                mode = "active",
                selectedTrackId = mainTrack.id
            )
        )

        assertEquals(mainTrack.id, insertion.clip.trackId)
        assertEquals(existing.timelineEnd, insertion.clip.timelineStart)
        assertEquals(CoreV2EditKind.INSERT, insertion.command.kind)
        assertEquals(mainTrack.id, insertion.command.targetTrackId)
        assertEquals(1, insertion.baseProject.tracks.single().clips.size)
    }

    @Test
    fun layerModeKeepsMainLayerEmptyAndCreatesAnIndependentVideoRow() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true
        )
        val insertion = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(mainTrack)),
                mediaAsset = videoAsset(),
                playheadFrame = 0L,
                mode = "layer"
            )
        )

        assertEquals(2, insertion.baseProject.tracks.size)
        assertTrue(insertion.baseProject.tracks.first { it.id == mainTrack.id }.isMainLayer)
        assertTrue(insertion.baseProject.tracks.first { it.id == mainTrack.id }.clips.isEmpty())
        val layerTrack = insertion.baseProject.tracks.first { it.id == insertion.clip.trackId }
        assertEquals("Video 1", layerTrack.name)
        assertTrue(!layerTrack.isMainLayer)
        assertEquals(CoreV2EditKind.INSERT, insertion.command.kind)
        assertEquals(layerTrack.id, insertion.command.targetTrackId)
    }

    @Test
    fun successiveLayerImportsGetDistinctRowsAndStartAtRequestedPlayhead() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true
        )
        val first = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(mainTrack)),
                mediaAsset = videoAsset(),
                playheadFrame = 0L,
                mode = "layer"
            )
        )
        val afterFirst = first.baseProject.copy(
            tracks = first.baseProject.tracks.map { track ->
                if (track.id == first.clip.trackId) track.copy(clips = listOf(first.clip)) else track
            }
        )
        val second = requireNotNull(
            AddToTimelineController.createClipInsertionPlan(
                project = afterFirst,
                mediaAsset = videoAsset().copy(assetId = "second-video"),
                playheadFrame = 120L,
                mode = "layer"
            )
        )

        assertEquals("Video 2", second.baseProject.tracks.first { it.id == second.clip.trackId }.name)
        assertEquals(120L, second.clip.timelineStart)
        assertTrue(second.baseProject.tracks.first { it.id == mainTrack.id }.clips.isEmpty())
        assertEquals(1, second.baseProject.tracks.first { it.id == first.clip.trackId }.clips.size)
    }

    @Test
    fun overflowingTimelinePlacementRejectsWithoutCreatingAClip() {
        val videoTrack = TimelineTrack(
            id = "video-track",
            name = "Video 1",
            type = TrackType.VIDEO,
            clips = listOf(
                TimelineClip(
                    id = "existing",
                    trackId = "video-track",
                    mediaId = "existing-media",
                    name = "existing.mp4",
                    sourceIn = 0L,
                    sourceOut = 100L,
                    timelineStart = 0L
                )
            )
        )
        assertNull(
            AddToTimelineController.createClipInsertionPlan(
                project = project(listOf(videoTrack)),
                mediaAsset = videoAsset(),
                playheadFrame = Long.MAX_VALUE - 10L
            )
        )
    }
}
