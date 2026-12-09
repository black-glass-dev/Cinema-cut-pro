package com.example.timeline.media

import com.example.timeline.export.backend.BoundedCodecEventLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedCodecEventLogTest {
    @Test fun retainsOnlyRecentBoundedEntriesAndTruncatesLongMessages() {
        val log = BoundedCodecEventLog(capacity = 2)
        log.add("one")
        log.add("x".repeat(500))
        log.add("three")
        assertEquals(listOf("x".repeat(360), "three"), log.snapshot())
        assertTrue(log.render().length < 400)
    }
}
