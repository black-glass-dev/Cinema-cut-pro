package com.example.timeline.ui.viewport

import kotlin.math.exp

/** Small, testable coordinate helpers shared by the on-canvas layer transform gesture. */
internal object LayerTransformGestureMath {
    fun fitScale(viewportWidthPx: Float, viewportHeightPx: Float, projectWidth: Float, projectHeight: Float): Float =
        minOf(
            viewportWidthPx / projectWidth.coerceAtLeast(1f),
            viewportHeightPx / projectHeight.coerceAtLeast(1f)
        ).coerceAtLeast(0.0001f)

    fun projectDelta(viewportDeltaPx: Float, fitScale: Float): Float =
        viewportDeltaPx / fitScale.coerceAtLeast(0.0001f)

    /** Exponential keeps pinch-like corner dragging responsive at both small and large scales. */
    fun scaleFactor(
        deltaXProject: Float,
        deltaYProject: Float,
        cornerX: Float,
        cornerY: Float,
        projectWidth: Float,
        projectHeight: Float
    ): Float {
        val logarithmicDelta = (
            deltaXProject * cornerX / projectWidth.coerceAtLeast(1f) +
                deltaYProject * cornerY / projectHeight.coerceAtLeast(1f)
            ) * 1.5f
        return exp(logarithmicDelta.coerceIn(-12f, 12f))
    }
}
