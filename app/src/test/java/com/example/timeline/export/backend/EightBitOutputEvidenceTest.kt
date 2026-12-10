package com.example.timeline.export.backend

import org.junit.Assert.assertEquals
import org.junit.Test

class EightBitOutputEvidenceTest {
    @Test fun avcEightBitRequiresAndroidProfileAndDescriptorDepth() {
        assertEquals(EightBitEvidenceVerdict.VERIFIED, classifyEightBitOutputEvidence(1, setOf(1, 2, 8), null, 8, 8))
        assertEquals(EightBitEvidenceVerdict.UNKNOWN, classifyEightBitOutputEvidence(null, setOf(1, 2, 8), null, 8, 8))
        assertEquals(EightBitEvidenceVerdict.MISMATCH, classifyEightBitOutputEvidence(1, setOf(1, 2, 8), null, 10, 10))
    }

    @Test fun hevcEightBitRequiresMainProfileEightBitDescriptorAndEightBitSps() {
        assertEquals(EightBitEvidenceVerdict.VERIFIED, classifyEightBitOutputEvidence(1, setOf(1), 1, 8, 8, 8, 8, requireHevcSps = true))
        assertEquals(EightBitEvidenceVerdict.MISMATCH, classifyEightBitOutputEvidence(1, setOf(1), 1, 8, 8, 10, 10, requireHevcSps = true))
        assertEquals(EightBitEvidenceVerdict.CONFLICT, classifyEightBitOutputEvidence(1, setOf(1), 1, 8, 8, 10, 10, requireHevcSps = true, evidenceConflict = true))
        assertEquals(EightBitEvidenceVerdict.UNKNOWN, classifyEightBitOutputEvidence(1, setOf(1), 1, 8, 8, requireHevcSps = true))
    }
}
