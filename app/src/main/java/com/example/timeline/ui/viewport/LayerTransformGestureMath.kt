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

    /** Returns the centered source rectangle when media is fitted inside the project canvas. */
    fun fitContentSize(frameWidth: Float, frameHeight: Float, contentAspectRatio: Float): Pair<Float, Float> {
        val width = frameWidth.coerceAtLeast(1f)
        val height = frameHeight.coerceAtLeast(1f)
        val frameRatio = width / height
        val ratio = contentAspectRatio.takeIf { it.isFinite() && it > 0f } ?: frameRatio
        return if (ratio >= frameRatio) width to (width / ratio) else (height * ratio) to height
    }

    /** Converts an inverse-transformed source-space delta into on-screen hit-test pixels. */
    fun screenDistanceForHitTest(
        deltaX: Float,
        deltaY: Float,
        scaleX: Float,
        scaleY: Float,
        viewportScale: Float
    ): Float = kotlin.math.hypot(
        (deltaX * scaleX).toDouble(),
        (deltaY * scaleY).toDouble()
    ).toFloat() * viewportScale.coerceAtLeast(0.0001f)

    /**
     * Returns an intuitive proportional resize factor from a corner drag. Project coordinates
     * have already been inverse-transformed, so positive outward movement grows the content.
     */
    fun proportionalScaleFactor(
        startX: Float,
        startY: Float,
        currentX: Float,
        currentY: Float,
        cornerX: Float,
        cornerY: Float,
        halfWidth: Float,
        halfHeight: Float
    ): Float {
        val outwardDelta = (currentX - startX) * cornerX + (currentY - startY) * cornerY
        val referenceDistance = (halfWidth + halfHeight).coerceAtLeast(1f)
        return (1f + outwardDelta / referenceDistance).coerceIn(0.03f, 100f)
    }

    /** Legacy exponential helper retained for callers that use a normalized drag model. */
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
