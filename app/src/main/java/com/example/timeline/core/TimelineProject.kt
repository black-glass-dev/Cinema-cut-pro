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

/** Main Layer determines duration once populated; layer-only Node Video projects remain previewable. */
fun TimelineProject.mainLayerEndFrame(): Long =
    mainLayerTrack()?.clips?.filter { it.isEnabled }?.maxOfOrNull { it.timelineEnd } ?: 0L

/** Node Video can start with only overlay rows, so use their end until a Main sequence is created. */
fun TimelineProject.renderDurationEndFrame(): Long {
    val mainEnd = mainLayerEndFrame()
    if (mainEnd > 0L) return mainEnd
    return tracks.asSequence()
        .filter { it.type == TrackType.VIDEO && it.isVisible }
        .flatMap { it.clips.asSequence() }
        .filter { it.isEnabled }
        .maxOfOrNull { it.timelineEnd } ?: 0L
}
