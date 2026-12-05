package com.example.timeline.engine.edit

import com.example.timeline.core.CoreV2EditCommand
import com.example.timeline.core.CoreV2EditKind
import com.example.timeline.core.Rational
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineFrameMath
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import com.example.timeline.core.transform.ClipTransform
import com.example.timeline.core.transform.TransformParams
import com.example.timeline.media.FrameRate
import com.example.timeline.media.MediaAsset
import java.util.UUID

data class TimelineClipInsertionPlan(
    /** May include a newly-created empty track, but never contains the proposed clip. */
    val baseProject: TimelineProject,
    val command: CoreV2EditCommand,
    val clip: TimelineClip
)

/** Builds an insertion request; only Timeline Core v2 may validate or apply the clip edit. */
object AddToTimelineController {
    private val numberedVideoRow = Regex("^(?:Video|Layer)\\s+(\\d+)$", RegexOption.IGNORE_CASE)

    /** Keeps imported video rows uniquely and sequentially named, without counting the Main row. */
    fun videoTrackNameFor(project: TimelineProject, targetTrackId: String): String {
        val mainId = project.tracks.firstOrNull { it.type == TrackType.VIDEO && it.isMainLayer }?.id
        val target = project.tracks.firstOrNull { it.id == targetTrackId && it.type == TrackType.VIDEO }
        val otherNumbers = project.tracks.asSequence()
            .filter { it.type == TrackType.VIDEO && it.id != mainId && it.id != targetTrackId }
            .mapNotNull { track -> numberedVideoRow.matchEntire(track.name)?.groupValues?.get(1)?.toIntOrNull() }
            .filter { it > 0 }
            .toSet()
        val targetNumber = target?.name?.let { numberedVideoRow.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
            ?.takeIf { it > 0 && it !in otherNumbers }
            ?: firstAvailableRowNumber(otherNumbers)
        return "Video $targetNumber"
    }

    private fun nextVideoTrackName(project: TimelineProject): String {
        val mainId = project.tracks.firstOrNull { it.type == TrackType.VIDEO && it.isMainLayer }?.id
        val usedNumbers = project.tracks.asSequence()
            .filter { it.type == TrackType.VIDEO && it.id != mainId }
            .mapNotNull { track -> numberedVideoRow.matchEntire(track.name)?.groupValues?.get(1)?.toIntOrNull() }
            .filter { it > 0 }
            .toSet()
        return "Video ${firstAvailableRowNumber(usedNumbers)}"
    }

    private fun firstAvailableRowNumber(usedNumbers: Set<Int>): Int {
        var candidate = 1
        while (candidate in usedNumbers && candidate < Int.MAX_VALUE) candidate++
        return candidate
    }

    fun determineTargetTrack(project: TimelineProject, mediaAsset: MediaAsset): TimelineTrack? {
        val targetType = if (mediaAsset.mimeType.startsWith("audio/")) TrackType.AUDIO else TrackType.VIDEO
        return project.tracks.firstOrNull { it.type == targetType && !it.isLocked }
    }

    /** Finds the first non-overlapping start at or after [desiredStart], rejecting overflow. */
    internal fun findEmptySpace(track: TimelineTrack, desiredStart: Long, duration: Long): Long? {
        if (desiredStart < 0L || duration <= 0L) return null
        var currentStart = desiredStart
        while (true) {
            val candidateEnd = try {
                Math.addExact(currentStart, duration)
            } catch (_: ArithmeticException) {
                return null
            }
            var latestOverlapEnd: Long? = null
            for (clip in track.clips) {
                val clipEnd = try {
                    Math.addExact(clip.timelineStart, clip.duration)
                } catch (_: ArithmeticException) {
                    return null
                }
                if (currentStart < clipEnd && candidateEnd > clip.timelineStart) {
                    latestOverlapEnd = maxOf(latestOverlapEnd ?: clipEnd, clipEnd)
                }
            }
            val nextStart = latestOverlapEnd ?: return currentStart
            if (nextStart <= currentStart) return null
            currentStart = nextStart
        }
    }

    /** The first video item is anchored at frame zero; later items start at the playhead. */
    internal fun resolveStartFrame(
        project: TimelineProject,
        targetTrack: TimelineTrack,
        playheadFrame: Long,
        duration: Long
    ): Long? {
        val hasExistingVideoClips = project.tracks.any { track ->
            track.type == TrackType.VIDEO && track.isVisible && track.clips.any { it.isEnabled }
        }
        val desiredStart = if (hasExistingVideoClips) playheadFrame.coerceAtLeast(0L) else 0L
        return findEmptySpace(targetTrack, desiredStart, duration)
    }

    /**
     * Creates a native insert request plus any empty-track metadata needed to host it. Unknown or
     * unrepresentable source durations reject rather than inventing a 150-frame placeholder.
     */
    fun createClipInsertionPlan(
        project: TimelineProject,
        mediaAsset: MediaAsset,
        playheadFrame: Long,
        mode: String = "active",
        selectedTrackId: String? = null
    ): TimelineClipInsertionPlan? {
        val durationProjectFrames = durationInProjectFrames(project, mediaAsset) ?: return null
        var baseProject = project
        val hasVideo = mediaAsset.metadata.hasVideo || mediaAsset.mimeType.startsWith("image/")
        val hasAudio = mediaAsset.metadata.hasAudio
        val targetType = when {
            hasVideo -> TrackType.VIDEO
            hasAudio -> TrackType.AUDIO
            else -> TrackType.VIDEO
        }
        val mainTrackId = baseProject.tracks.firstOrNull { it.type == TrackType.VIDEO && it.isMainLayer }?.id
        val targetTrack = when (mode) {
            "active" -> {
                val selected = selectedTrackId?.let { id ->
                    baseProject.tracks.firstOrNull { it.id == id && it.type == targetType && !it.isLocked && it.isVisible }
                }
                val existingEnabledVisibleVideo = baseProject.tracks.any { track ->
                    track.type == TrackType.VIDEO && track.isVisible && track.clips.any { it.isEnabled }
                }
                selected ?: baseProject.tracks.firstOrNull { track ->
                    track.type == targetType && track.isVisible && !track.isLocked &&
                        (targetType != TrackType.VIDEO ||
                            if (existingEnabledVisibleVideo) track.clips.any { it.isEnabled }
                            else track.clips.isEmpty())
                }
            }
            "layer" -> if (targetType == TrackType.VIDEO) {
                baseProject.tracks.firstOrNull { track ->
                    track.type == TrackType.VIDEO && track.id != mainTrackId && track.isVisible &&
                        !track.isLocked && track.clips.isEmpty()
                }
            } else {
                null
            }
            else -> null
        } ?: TimelineTrack(
            id = UUID.randomUUID().toString(),
            name = when (targetType) {
                TrackType.AUDIO -> "Audio ${baseProject.tracks.count { it.type == TrackType.AUDIO } + 1}"
                else -> nextVideoTrackName(baseProject)
            },
            type = targetType,
            height = if (targetType == TrackType.AUDIO) 80 else 100
        ).also { newTrack -> baseProject = baseProject.copy(tracks = baseProject.tracks + newTrack) }

        val startFrame = resolveStartFrame(baseProject, targetTrack, playheadFrame, durationProjectFrames)
            ?: return null
        val clip = TimelineClip(
            id = UUID.randomUUID().toString(),
            trackId = targetTrack.id,
            mediaId = mediaAsset.assetId,
            name = mediaAsset.metadata.originalFilename?.takeIf(String::isNotBlank) ?: mediaAsset.displayName,
            sourceIn = 0L,
            sourceOut = durationProjectFrames,
            timelineStart = startFrame,
            transform = if (mode == "layer" && hasVideo) {
                // Layer imports start as a centered picture-in-picture overlay; the base Main
                // Layer remains visible around it. Users can resize/reposition it after insertion.
                ClipTransform(
                    transformParams = TransformParams(scaleX = 0.62f, scaleY = 0.62f)
                )
            } else ClipTransform()
        )
        return TimelineClipInsertionPlan(
            baseProject = baseProject,
            command = CoreV2EditCommand(
                kind = CoreV2EditKind.INSERT,
                targetTrackId = targetTrack.id,
                insertedClip = clip
            ),
            clip = clip
        )
    }

    private fun durationInProjectFrames(project: TimelineProject, mediaAsset: MediaAsset): Long? {
        val projectRate = project.settings.getFpsRational()
        val metadata = mediaAsset.metadata
        val durationFrames = if (metadata.durationUs > 0L) {
            TimelineFrameMath.framesFromMicroseconds(metadata.durationUs, projectRate)
        } else {
            val sourceFrameRate: FrameRate? = metadata.exactFrameRate ?: metadata.estimatedFrameRate
            if (metadata.durationFramesInSourceRate <= 0L || sourceFrameRate == null) {
                null
            } else {
                TimelineFrameMath.convertFrameCount(
                    frameCount = metadata.durationFramesInSourceRate,
                    sourceNumerator = sourceFrameRate.numerator,
                    sourceDenominator = sourceFrameRate.denominator,
                    projectNumerator = projectRate.numerator,
                    projectDenominator = projectRate.denominator
                )
            }
        }
        return durationFrames?.takeIf { it > 0L }
    }
}
