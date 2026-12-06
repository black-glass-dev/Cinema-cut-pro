package com.example.timeline.core

/**
 * Still images have no natural source duration. The project setting supplies their initial clip
 * length, while the editor exposes a generous virtual source range so the right trim handle can
 * extend the hold well beyond that initial default.
 */
object StillImageDurationPolicy {
    const val MAX_DURATION_SECONDS: Long = 24L * 60L * 60L

    fun maximumFrames(frameRate: Rational): Long =
        TimelineFrameMath.framesFromMilliseconds(MAX_DURATION_SECONDS * 1_000L, frameRate)
            ?.takeIf { it > 0L } ?: Long.MAX_VALUE
}
