package com.example.timeline.core

import com.example.timeline.engine.native.v2.NativeTimelineCoreV2
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAssetType
import com.example.timeline.media.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineCoreV2AdapterTest {
    @Test
    fun testGroupIdAndGroupLockAreSerializedIntoNativeClipPayload() {
        val linkedGroupId = "av-pair-1"
        val video = TimelineClip(
            id = "video",
            trackId = "video-track",
            mediaId = "video-media",
            name = "video.mp4",
            sourceIn = 0L,
            sourceOut = 100L,
            timelineStart = 0L,
            metadata = mapOf("linkedGroupId" to linkedGroupId),
            isGroupLocked = true
        )
        val audio = TimelineClip(
            id = "audio",
            trackId = "audio-track",
            mediaId = "audio-media",
            name = "audio.wav",
            sourceIn = 0L,
            sourceOut = 100L,
            timelineStart = 0L,
            metadata = mapOf("linkedGroupId" to linkedGroupId),
            isGroupLocked = true
        )
        val ungrouped = TimelineClip(
            id = "still",
            trackId = "audio-track",
            mediaId = "still-media",
            name = "still.png",
            sourceIn = 0L,
            sourceOut = 100L,
            timelineStart = 100L
        )
        val project = TimelineProject(
            id = "group-project",
            settings = ProjectSettings(projectId = "group-project", projectName = "Linked group"),
            tracks = listOf(
                TimelineTrack("video-track", "Video", TrackType.VIDEO, clips = listOf(video)),
                TimelineTrack("audio-track", "Audio", TrackType.AUDIO, clips = listOf(audio, ungrouped))
            )
        )

        val packed = TimelineCoreV2Adapter.packProject(project, emptyList())
        val linkedGroupNumericId = packed.groupIds.idFor(linkedGroupId)

        assertTrue(linkedGroupNumericId != 0L)
        assertEquals(linkedGroupNumericId, packed.clipData[8])
        assertEquals(linkedGroupNumericId, packed.clipData[17])
        assertTrue(packed.clipData[7] and 2L != 0L)
        assertTrue(packed.clipData[16] and 2L != 0L)
        assertEquals(0L, packed.clipData[26])
        assertEquals(0L, packed.clipData[25] and 2L)
    }

    @Test
    fun testGroupLockCommandPacksExplicitBooleanForNativeCore() {
        val clip = TimelineClip(
            id = "clip",
            trackId = "track",
            mediaId = "media",
            name = "clip.mp4",
            sourceIn = 0L,
            sourceOut = 100L,
            timelineStart = 0L,
            metadata = mapOf("linkedGroupId" to "linked-1")
        )
        val project = TimelineProject(
            id = "lock-project",
            settings = ProjectSettings(projectId = "lock-project", projectName = "Group lock"),
            tracks = listOf(TimelineTrack("track", "Video", TrackType.VIDEO, clips = listOf(clip)))
        )

        val lockPayload = TimelineCoreV2Adapter.packProject(
            project,
            listOf(
                CoreV2EditCommand(
                    kind = CoreV2EditKind.SET_GROUP_LOCK,
                    clipId = clip.id,
                    groupLocked = true
                )
            )
        ).commandData
        val unlockPayload = TimelineCoreV2Adapter.packProject(
            project,
            listOf(
                CoreV2EditCommand(
                    kind = CoreV2EditKind.SET_GROUP_LOCK,
                    clipId = clip.id,
                    groupLocked = false
                )
            )
        ).commandData

        assertEquals(9L, lockPayload[1])
        assertEquals(1L, lockPayload[6])
        assertEquals(0L, unlockPayload[6])
    }

    @Test
    fun mainLayerInsertPacksTheInsertedClipAndExactMainTrackId() {
        val mainTrack = TimelineTrack(
            id = "main",
            name = "Main Layer",
            type = TrackType.VIDEO,
            isMainLayer = true
        )
        val project = TimelineProject(
            id = "easy-import-project",
            settings = ProjectSettings(projectId = "easy-import-project", projectName = "Easy import"),
            tracks = listOf(mainTrack),
            mediaAssets = listOf(
                MediaAsset(
                    assetId = "imported-media",
                    projectId = "easy-import-project",
                    displayName = "sample.mp4",
                    originalUriString = "file:///sample.mp4",
                    persistedUriPermission = true,
                    mimeType = "video/mp4",
                    fileSizeBytes = 1L,
                    importedAt = 0L,
                    modifiedAt = 0L,
                    assetType = MediaAssetType.VIDEO,
                    metadata = MediaMetadata(
                        durationUs = 10_000_000L,
                        durationFramesInSourceRate = 240L,
                        containerFormat = "mp4",
                        bitrate = 0L,
                        width = 1920,
                        height = 1080,
                        rotationDegrees = 0,
                        pixelAspectRatio = 1f,
                        videoStreams = emptyList(),
                        audioStreams = emptyList(),
                        hasVideo = true,
                        hasAudio = false,
                        isVariableFrameRate = false,
                        estimatedFrameRate = null,
                        exactFrameRate = null,
                        timecodeStart = null,
                        creationTime = null
                    )
                )
            )
        )
        val clip = TimelineClip(
            id = "imported-video",
            trackId = mainTrack.id,
            mediaId = "imported-media",
            name = "sample.mp4",
            sourceIn = 0L,
            sourceOut = 240L,
            timelineStart = 0L
        )

        val packed = TimelineCoreV2Adapter.packProject(
            project,
            listOf(
                CoreV2EditCommand(
                    kind = CoreV2EditKind.INSERT,
                    targetTrackId = mainTrack.id,
                    insertedClip = clip
                )
            )
        )

        assertEquals(1L, packed.commandData[0])
        assertEquals(CoreV2EditKind.INSERT.nativeCode, packed.commandData[1])
        assertEquals(packed.trackIds.idFor(mainTrack.id), packed.commandData[4])
        assertEquals(1L, packed.commandData[10])
        assertEquals(packed.clipIds.idFor(clip.id), packed.commandData[11])
        assertEquals(packed.trackIds.idFor(mainTrack.id), packed.commandData[12])
        assertEquals(0L, packed.clipData.size.toLong())
    }

    @Test
    fun testINV15_NativeUnavailableRejectsPreviewCommitAndSnapWithoutFallback() {
        NativeTimelineCoreV2.markUnavailable()
        val clip = TimelineClip(
            id = "clip",
            trackId = "track",
            mediaId = "media",
            name = "clip.mp4",
            sourceIn = 0L,
            sourceOut = 100L,
            timelineStart = 0L
        )
        val project = TimelineProject(
            id = "project",
            settings = ProjectSettings(projectId = "project", projectName = "Core v2 unavailable"),
            tracks = listOf(TimelineTrack("track", "Video", TrackType.VIDEO, clips = listOf(clip)))
        )
        val before = project
        val command = CoreV2EditCommand(
            kind = CoreV2EditKind.MOVE,
            clipId = clip.id,
            targetTrackId = clip.trackId,
            targetFrame = 10L
        )

        val preview = TimelineCoreV2Adapter.previewEdit(project, command)
        val commit = TimelineCoreV2Adapter.commitEdits(project, listOf(command))
        val snap = TimelineCoreV2Adapter.snap(project, inputFrame = 1L, playheadFrame = 0L, thresholdFrames = 2L)

        assertTrue(preview is CoreV2EditOutcome.Rejected)
        assertEquals("TL_E_NATIVE_UNAVAILABLE", (preview as CoreV2EditOutcome.Rejected).errorCode)
        assertTrue(commit is CoreV2EditOutcome.Rejected)
        assertEquals("TL_E_NATIVE_UNAVAILABLE", (commit as CoreV2EditOutcome.Rejected).errorCode)
        assertTrue(snap is CoreV2SnapOutcome.Rejected)
        assertEquals("TL_E_NATIVE_UNAVAILABLE", (snap as CoreV2SnapOutcome.Rejected).errorCode)
        assertEquals(before, project)
        assertEquals(0L, project.tracks.single().clips.single().timelineStart)
    }
}
