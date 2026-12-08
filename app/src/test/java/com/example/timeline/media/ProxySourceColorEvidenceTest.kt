package com.example.timeline.media

import org.junit.Assert.assertEquals
import org.junit.Test

class ProxySourceColorEvidenceTest {
    @Test
    fun missingBitDepthRemainsUnknownRatherThanFalse() {
        val evidence = ProxySourceColorEvidence.merge(null, null, null, null)
        assertEquals(null, evidence.isGreaterThan8Bit)
        assertEquals(null, evidence.bitDepth)
    }

    @Test
    fun projectMetadataWinsOverExtractorAndBitDepthIsIndependentOfAvcProfile() {
        val evidence = ProxySourceColorEvidence.merge(10, 8, 3, 6)
        assertEquals(10, evidence.bitDepth)
        assertEquals(true, evidence.isGreaterThan8Bit)
        assertEquals(3, evidence.colorTransfer)
    }

    @Test
    fun invalidZeroMetadataDoesNotBecomeAFalseSdrOrEightBitAssertion() {
        val evidence = ProxySourceColorEvidence.merge(0, 0, 0, 0)
        assertEquals(null, evidence.isGreaterThan8Bit)
        assertEquals(null, evidence.colorTransfer)
    }
}
