package com.example.timeline.export.backend

import org.junit.Assert.assertEquals
import org.junit.Test

class Main10OutputEvidenceTest {
    private val expectedAndroid = setOf(7) // opaque test value: compared only to same Android API field
    private val incompatibleAndroid = 8

    @Test fun missingAndroidProfileAcceptsCompleteIndependentMain10Evidence() {
        assertEquals(
            Main10EvidenceVerdict.VERIFIED,
            classifyMain10OutputEvidence(null, expectedAndroid, 2, 10, 10, 1),
        )
    }

    @Test fun confirmedMain8IsMismatch() {
        assertEquals(
            Main10EvidenceVerdict.MISMATCH,
            classifyMain10OutputEvidence(null, expectedAndroid, 1, 8, 8, 1),
        )
    }

    @Test fun missingNativeEvidenceIsUnknown() {
        assertEquals(
            Main10EvidenceVerdict.UNKNOWN,
            classifyMain10OutputEvidence(null, expectedAndroid, null, null, null, null),
        )
    }

    @Test fun malformedOrUnsupportedProfileIsMismatch() {
        assertEquals(
            Main10EvidenceVerdict.MISMATCH,
            classifyMain10OutputEvidence(null, expectedAndroid, 99, 10, 10, 1),
        )
    }

    @Test fun profileAndDepthConflictIsNotAccepted() {
        assertEquals(
            Main10EvidenceVerdict.CONFLICT,
            classifyMain10OutputEvidence(null, expectedAndroid, 2, 8, 10, 1),
        )
        assertEquals(
            Main10EvidenceVerdict.CONFLICT,
            classifyMain10OutputEvidence(null, expectedAndroid, 1, 10, 10, 1),
        )
    }

    @Test fun incompatibleAndroidProfileConflictsWithVerifiedMain10() {
        assertEquals(
            Main10EvidenceVerdict.CONFLICT,
            classifyMain10OutputEvidence(incompatibleAndroid, expectedAndroid, 2, 10, 10, 1),
        )
    }

    @Test fun zeroDepthAndMissingChromaRemainUnknown() {
        assertEquals(
            Main10EvidenceVerdict.UNKNOWN,
            classifyMain10OutputEvidence(null, expectedAndroid, 2, 10, 0, 1),
        )
    }
}
