package com.example.model.adjustments.engine

import org.junit.Assert.*
import org.junit.Test

class GlErrorDrainTest {
    @Test
    fun emptyingQueueIsReportedAsHealthy() {
        var reads = 0
        val result = drainGlErrorQueue({
            reads++
            if (reads < 3) 0x0500 + reads else 0
        }, noError = 0)
        assertTrue(result.drained)
        assertEquals(listOf(0x0501, 0x0502), result.errorCodes)
        assertEquals(3, result.reads)
        assertEquals(0, result.lastError)
    }

    @Test
    fun successfulCleanupWithCurrentContextIsHealthy() {
        val cleanup = drainGlErrorQueue({ 0 }, noError = 0)
        requireHealthyGlProbe("precision probe cleanup", contextCurrent = true, drain = cleanup)
        assertTrue(cleanup.drained)
        assertTrue(cleanup.errorCodes.isEmpty())
    }

    @Test
    fun persistentErrorStopsAtLimitAndIsNotHealthy() {
        var reads = 0
        val result = drainGlErrorQueue({ reads++; 0x0507 }, noError = 0, maxReads = 4)
        assertFalse(result.drained)
        assertEquals(4, reads)
        assertEquals(4, result.reads)
        assertEquals(0x0507, result.lastError)
        assertTrue(runCatching { requireHealthyGlProbe("precision probe", true, result) }.isFailure)
    }

    @Test
    fun lostOrMissingContextFailsProbeEvenIfQueueIsEmpty() {
        val empty = drainGlErrorQueue({ 0 }, noError = 0)
        assertTrue(runCatching { requireHealthyGlProbe("precision probe", false, empty) }.isFailure)
        val lost = drainGlErrorQueue({ 0x0507 }, noError = 0, maxReads = 1)
        assertTrue(runCatching { requireHealthyGlProbe("precision probe", true, lost) }.isFailure)
    }
}
