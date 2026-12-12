package com.example.ui.colorgrade

/** Keep direct manipulation synchronous; only non-gesture/programmatic changes may animate. */
internal fun sliderFillFraction(isDragging: Boolean, fingerFraction: Float, animatedFraction: Float): Float =
    if (isDragging) fingerFraction else animatedFraction
