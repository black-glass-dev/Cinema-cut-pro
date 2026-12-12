package com.example.ui.export

import com.example.timeline.core.ClipType
import com.example.timeline.core.ProjectSettings
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import com.example.timeline.media.FrameRate
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAssetType
import com.example.timeline.media.MediaMetadata
import com.example.timeline.media.MotionCamRawFormat
import com.example.timeline.media.VideoStreamInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class RawProjectExportEligibilityTest {
    private fun source(id: String, raw: Boolean, displayName: String = "$id.mov"): MediaAsset {
        val stream = VideoStreamInfo(
            codecName = if (raw) "motioncam-raw" else "h264",
            codecMime = if (raw) MotionCamRawFormat.MIME_TYPE else "video/avc",
            codecProfile = null,
            codecLevel = null,
            width = 1920,
            height = 1080,
            frameRate = FrameRate(30, 1),
            bitDepth = if (raw) 12 else 8,
            chromaSubsampling = if (raw) "Bayer" else "4:2:0",
            colorStandard = null,
            colorTransfer = null,
            colorRange = null,
            isHdr = false,
            isLog = false,
            detectedLogProfile = null,
            hardwareDecodeSupported = false,
            softwareDecodeSupported = true,
            requiresProxy = false,
            requiresTranscode = false
        )
        return MediaAsset(
            assetId = id,
            projectId = "p",
            displayName = displayName,
            originalUriString = "content://media/$id",
            persistedUriPermission = true,
            mimeType = if (raw) MotionCamRawFormat.MIME_TYPE else "video/quicktime",
            fileSizeBytes = 1,
            importedAt = 0,
            modifiedAt = 0,
            assetType = MediaAssetType.VIDEO,
            metadata = MediaMetadata(
                durationUs = 1_000_000,
                durationFramesInSourceRate = 30,
                containerFormat = if (raw) "MotionCam RAW (MCRAW v3)" else "mov",
                bitrate = 1,
                width = 1920,
                height = 1080,
                rotationDegrees = 0,
                pixelAspectRatio = 1f,
                videoStreams = listOf(stream),
                audioStreams = emptyList(),
                hasVideo = true,
                hasAudio = false,
                isVariableFrameRate = false,
                estimatedFrameRate = FrameRate(30, 1),
                exactFrameRate = FrameRate(30, 1),
                timecodeStart = null,
                creationTime = null
            )
        )
    }

    private fun project(vararg sources: MediaAsset): TimelineProject = TimelineProject(
        id = "p",
        settings = ProjectSettings(projectId = "p", projectName = "eligibility"),
        tracks = listOf(
            TimelineTrack(
                id = "v",
                name = "Video",
                type = TrackType.VIDEO,
                clips = sources.mapIndexed { index, asset ->
                    TimelineClip(
                        id = "clip-$index",
                        trackId = "v",
                        mediaId = asset.assetId,
                        name = asset.displayName,
                        sourceIn = 0,
                        sourceOut = 1,
                        timelineStart = index.toLong(),
                        type = ClipType.MEDIA
                    )
                }
            )
        ),
        mediaAssets = sources.toList()
    )

    @Test fun verifiedMcrawHeaderMetadataAllowsRawOnlyClass() {
        assertEquals(RawProjectExportEligibility.RAW_ONLY, classifyRawProjectExportEligibility(project(source("r", true))))
    }

    @Test fun movNameAndContainerDoNotTurnOrdinaryVideoIntoRaw() {
        assertEquals(RawProjectExportEligibility.NO_RAW_SOURCES, classifyRawProjectExportEligibility(project(source("n", false, "camera.mcraw"))))
    }

    @Test fun mixedVisibleVideoSourcesAreReportedAsMixed() {
        assertEquals(
            RawProjectExportEligibility.MIXED_RAW_AND_NON_RAW,
            classifyRawProjectExportEligibility(project(source("r", true), source("n", false)))
        )
    }

    @Test fun malformedOrMissingMediaEvidenceIsIndeterminate() {
        val unknown = source("u", false).copy(metadata = source("u", false).metadata.copy(hasVideo = false, videoStreams = emptyList()))
        assertEquals(RawProjectExportEligibility.INDETERMINATE, classifyRawProjectExportEligibility(project(unknown)))
    }
}
