package com.example.timeline.core

import com.example.timeline.core.*
import com.example.timeline.media.MediaAsset
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class TimelineProject(
    val id: String = UUID.randomUUID().toString(),
    val settings: ProjectSettings,
    val tracks: List<TimelineTrack> = emptyList(),
    val markers: List<TimelineMarker> = emptyList(),
    val sequences: List<TimelineSequence> = emptyList(),
    val mediaAssets: List<MediaAsset> = emptyList()
) {
    val name: String get() = settings.projectName
}

/** Explicit Main Layer wins; legacy projects keep their first video row as the base sequence. */
fun TimelineProject.mainLayerTrack(): TimelineTrack? =
    tracks.firstOrNull { it.type == TrackType.VIDEO && it.isMainLayer }
        ?: tracks.firstOrNull { it.type == TrackType.VIDEO && it.clips.any { clip -> clip.isEnabled } }
        ?: tracks.firstOrNull { it.type == TrackType.VIDEO }

/** Main Layer determines project duration; overlay tails remain persisted but outside the render range. */
fun TimelineProject.mainLayerEndFrame(): Long =
    mainLayerTrack()?.clips?.filter { it.isEnabled }?.maxOfOrNull { it.timelineEnd } ?: 0L
