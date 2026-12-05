package com.example.timeline.engine.preview

import com.example.timeline.core.Rational

/** Monotonic wall-clock to project-frame conversion used only when a decoder stops reporting time. */
internal object ProjectPlaybackClock {
    fun frameAt(startFrame: Long, elapsedMs: Long, frameRate: Rational): Long {
        val numerator = frameRate.numerator.toLong()
        val denominator = frameRate.denominator.toLong()
        if (startFrame < 0L || elapsedMs <= 0L || numerator <= 0L || denominator <= 0L) {
            return startFrame.coerceAtLeast(0L)
        }
        val elapsedFrames = try {
            Math.multiplyExact(elapsedMs, numerator) / Math.multiplyExact(1_000L, denominator)
        } catch (_: ArithmeticException) {
            Long.MAX_VALUE
        }
        return try {
            Math.addExact(startFrame, elapsedFrames)
        } catch (_: ArithmeticException) {
            Long.MAX_VALUE
        }
    }
}
