package com.example.model.adjustments.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sony S-Log3 CURVE-ONLY reference checks (Sony Technical Summary, S-Log3 formula).
 * These tests do NOT validate S-Gamut3.Cine primaries/matrices, decoder-to-GL range or
 * transfer behavior, encoded pixels, or equivalence to MCpro24fps mslog3.
 */
class SLog3CurveReferenceTest {
    private val curve = SLog3Transform()

    @Test fun publishedCodeValueAnchors() {
        assertEquals(95.0 / 1023.0, curve.delinearize(0.0f).toDouble(), 1e-6)
        assertEquals(420.0 / 1023.0, curve.delinearize(0.18f).toDouble(), 1e-6)
        assertEquals(597.9 / 1023.0, curve.delinearize(0.9f).toDouble(), 2e-4)
        assertEquals(0.18, curve.linearize(420.0f / 1023.0f).toDouble(), 2e-5)
    }

    @Test fun publishedPiecewiseBoundaryIsContinuous() {
        val codeBreak = 171.2102946929 / 1023.0
        val linearAtCodeBreak = (codeBreak - 95.0 / 1023.0) * 0.01125 / ((171.2102946929 - 95.0) / 1023.0)
        assertEquals(0.01125, linearAtCodeBreak, 1e-10)
        assertEquals(
            curve.linearize((codeBreak - 1e-6).toFloat()).toDouble(),
            curve.linearize((codeBreak + 1e-6).toFloat()).toDouble(),
            2e-6
        )
        assertEquals(
            curve.delinearize(0.01125f - 1e-6f).toDouble(),
            curve.delinearize(0.01125f + 1e-6f).toDouble(),
            1.3e-5
        )
    }

    @Test fun publishedCurveRoundTripsReferencePoints() {
        for (linear in listOf(0f, 0.005f, 0.01125f, 0.18f, 0.9f, 1f)) {
            assertEquals(linear.toDouble(), curve.linearize(curve.delinearize(linear)).toDouble(), 2e-5)
        }
    }
}
