package com.example.timeline.engine.preview

import com.example.timeline.core.ClipType
import com.example.timeline.core.Rational
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineFrameMath
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TrackType
import com.example.timeline.core.mainLayerTrack
import com.example.timeline.core.renderDurationEndFrame

/** Read-only preview lookup and exact integer frame/time conversion helpers. */
object TimelineFrameResolver {
    /** Base-sequence clip driving editor playback; overlay rows are rendered independently. */
    fun getMainLayerVideoClipAtFrame(project: TimelineProject, frame: Long): TimelineClip? {
        if (frame < 0L || frame >= project.renderDurationEndFrame()) return null
        val track = project.mainLayerTrack()?.takeIf { it.isVisible }
        val mainClip = track?.clips?.firstOrNull {
            it.isEnabled && it.type != ClipType.ADJUSTMENT && containsFrame(it, frame)
        }
        // When the Main Layer is empty or in a gap, drive the preview from the lowest visible
        // layer. The remaining active layers are composed above it by LayeredPreviewOverlay.
        return mainClip ?: getVisibleVideoLayersAtFrame(project, frame).firstOrNull()?.first
    }

    /** All active video clips in stable bottom-to-top order for simultaneous viewport composition. */
    fun getVisibleVideoLayersAtFrame(project: TimelineProject, frame: Long): List<Pair<TimelineClip, Int>> {
        if (frame < 0L || frame >= project.renderDurationEndFrame()) return emptyList()
        val mainId = project.mainLayerTrack()?.id
        return project.tracks.withIndex()
            .filter { (_, track) -> track.type == TrackType.VIDEO && track.isVisible }
            .sortedWith(compareBy<IndexedValue<com.example.timeline.core.TimelineTrack>> {
                if (it.value.id == mainId) Int.MIN_VALUE else it.value.layerZOrder
            }.thenBy { it.index })
            .flatMap { indexed ->
                indexed.value.clips.filter { clip ->
                    clip.isEnabled && clip.type != ClipType.ADJUSTMENT && containsFrame(clip, frame)
                }.map { clip -> clip to indexed.index }
            }
    }

    /** Finds the next playable video clip; an empty Main Layer permits Node Video layer traversal. */
    fun getNextVisibleVideoClip(project: TimelineProject, frame: Long): TimelineClip? {
        if (frame < 0L) return null
        val mainTrack = project.mainLayerTrack()?.takeIf { it.isVisible }
        val mainHasContent = mainTrack?.clips?.any { it.isEnabled } == true
        val orderedTracks = if (mainHasContent) {
            listOfNotNull(mainTrack)
        } else {
            project.tracks.withIndex()
                .filter { (_, track) -> track.type == TrackType.VIDEO && track.isVisible }
                .sortedWith(compareBy<IndexedValue<com.example.timeline.core.TimelineTrack>> {
                    if (it.value.id == mainTrack?.id) Int.MIN_VALUE else it.value.layerZOrder
                }.thenBy { it.index })
                .map { it.value }
        }
        return orderedTracks.withIndex()
            .flatMap { (trackOrder, track) ->
                track.clips.asSequence()
                    .filter { it.isEnabled && it.type != ClipType.ADJUSTMENT && it.duration > 0L && it.timelineStart >= frame }
                    .map { it to trackOrder }
                    .toList()
            }
            .minWithOrNull(compareBy<Pair<TimelineClip, Int>> { it.first.timelineStart }.thenBy { it.second })
            ?.first
    }

    /** Finds the topmost visible video clip at the given project frame. */
    fun getTopmostVisibleVideoClip(project: TimelineProject, frame: Long): TimelineClip? =
        getTopmostVisibleVideoClipWithIndex(project, frame)?.first

    /** Finds the topmost visible video clip and its track index at the given project frame. */
    fun getTopmostVisibleVideoClipWithIndex(project: TimelineProject, frame: Long): Pair<TimelineClip, Int>? {
        if (frame < 0L || frame >= project.renderDurationEndFrame()) return null
        val mainTrackId = project.mainLayerTrack()?.id
        val reversedIndexedTracks = project.tracks.withIndex()
            .filter { (_, track) -> track.type == TrackType.VIDEO && track.isVisible }
            .sortedWith(compareBy<IndexedValue<com.example.timeline.core.TimelineTrack>> {
                if (it.value.id == mainTrackId) Int.MIN_VALUE else it.value.layerZOrder
            }.thenBy { it.index })
            .reversed()
        for ((index, track) in reversedIndexedTracks) {
            val clip = track.clips.firstOrNull { containsFrame(it, frame) && it.isEnabled && it.type != ClipType.ADJUSTMENT }
            if (clip != null) return clip to index
        }
        return null
    }

    /** Retrieves applicable visible adjustment layers above the supplied video-track index. */
    fun getAdjustmentLayersAtFrame(project: TimelineProject, frame: Long, aboveTrackIndex: Int): List<TimelineClip> =
        project.tracks.withIndex().asSequence().filter { (index, track) ->
            (track.type == TrackType.ADJUSTMENT || track.clips.any { it.type == ClipType.ADJUSTMENT }) &&
                track.isVisible && index > aboveTrackIndex
        }.flatMap { (_, track) ->
            track.clips.asSequence().filter { clip ->
                clip.type == ClipType.ADJUSTMENT && clip.isEnabled && containsFrame(clip, frame)
            }
        }.toList()

    /** Maps a project frame to a source frame, returning null rather than wrapping on overflow. */
    fun resolveSourceFrame(projectPlayheadFrame: Long, clip: TimelineClip): Long? {
        val offset = try {
            Math.subtractExact(projectPlayheadFrame, clip.timelineStart)
        } catch (_: ArithmeticException) {
            return null
        }
        return try {
            Math.addExact(clip.sourceIn, offset)
        } catch (_: ArithmeticException) {
            null
        }
    }

    /** Converts a non-negative frame count to microseconds with floor rounding. */
    fun convertFrameToMicroseconds(frame: Long, fpsNumerator: Int, fpsDenominator: Int): Long? =
        frameToMicroseconds(frame, Rational(fpsNumerator, fpsDenominator))

    fun frameToMicroseconds(frame: Long, frameRate: Rational): Long? =
        TimelineFrameMath.microsecondsFromFrames(frame, frameRate)

    /** Converts media microseconds to frame count with floor rounding. */
    fun microsecondsToFrames(timeUs: Long, frameRate: Rational): Long? =
        TimelineFrameMath.framesFromMicroseconds(timeUs, frameRate)

    private fun containsFrame(clip: TimelineClip, frame: Long): Boolean {
        val end = try {
            Math.addExact(clip.timelineStart, clip.duration)
        } catch (_: ArithmeticException) {
            return false
        }
        return frame >= clip.timelineStart && frame < end
    }
}
