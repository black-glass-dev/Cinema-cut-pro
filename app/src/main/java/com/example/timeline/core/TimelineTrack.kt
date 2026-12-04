package com.example.timeline.core

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class TimelineTrack(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: TrackType,
    val isLocked: Boolean = false,
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val isVisible: Boolean = true,
    val isExpanded: Boolean = true,
    val height: Int = 100,
    val clips: List<TimelineClip> = emptyList(),
    val markers: List<TimelineMarker> = emptyList(),
    /** Stable semantic identity for the fixed base row; old projects infer it from the first video row. */
    val isMainLayer: Boolean = false,
    /** Render order for layer tracks; higher values appear in front, independent of visible row order. */
    val layerZOrder: Int = 0,
    /** Pinned layers do not follow ripple operations on the main sequence. */
    val isLayerPinned: Boolean = false
)
