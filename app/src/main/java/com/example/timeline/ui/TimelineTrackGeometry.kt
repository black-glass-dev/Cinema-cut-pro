package com.example.timeline.ui

/** Vertical row geometry shared by hit testing, scrolling, virtualization, and clip placement. */
object TimelineTrackGeometry {
    fun rowTopPx(rowHeightsPx: List<Float>, trackIndex: Int, gapPx: Float): Float {
        if (trackIndex <= 0) return 0f
        return rowHeightsPx.take(trackIndex).sumOf { (it + gapPx).toDouble() }.toFloat()
    }

    fun totalHeightPx(rowHeightsPx: List<Float>, gapPx: Float): Float =
        rowHeightsPx.sumOf { (it + gapPx).toDouble() }.toFloat()

    fun rowHeightPx(rowHeightsPx: List<Float>?, trackIndex: Int, fallbackHeightPx: Float): Float =
        rowHeightsPx?.getOrNull(trackIndex)?.takeIf { it.isFinite() && it > 0f } ?: fallbackHeightPx
}
