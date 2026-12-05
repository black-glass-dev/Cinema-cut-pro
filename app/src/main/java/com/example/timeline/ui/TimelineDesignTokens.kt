package com.example.timeline.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Shared visual measurements for the portrait editor's reference-matched timeline surface. */
internal object TimelineDesignTokens {
    val Pane = Color(0xFF09090B)
    val TrackHeader = Color(0xFF101013)
    val Track = Color(0xFF0B0B0D)
    val Ruler = Color(0xFF101014)
    val Divider = Color(0xFF29292E)
    val Clip = Color(0xFF24262B)
    val Toolbar = Color(0xFF111114)
    val ToolbarButton = Color(0xFF1A1A1E)
    val Accent = Color(0xFFFF3B30)

    val TrackHeaderWidth = 36.dp
    val RulerHeight = 32.dp
    // Keep the primary row compact so the preview/editor split leaves more room for tracks.
    val MainTrackHeight = 56.dp
    val LayerTrackHeight = 32.dp
    val TrackHeight = MainTrackHeight
    val TrackGap = 4.dp
}
