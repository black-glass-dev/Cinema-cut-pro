package com.example.timeline.export

import com.example.timeline.export.model.ExportJobStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportProgressPresentationTest {
    @Test fun encodingFinalizingAndVerificationAreDistinctVisibleStages() {
        assertEquals("Encoding MP4", exportProgressStage(ExportJobStatus.ENCODING, "Encoding MP4"))
        assertEquals("Finalizing output", exportProgressStage(ExportJobStatus.ENCODING, "Finalizing output"))
        assertEquals("Verifying output", exportProgressStage(ExportJobStatus.ENCODING, "Verifying output"))
        assertTrue(exportEtaIsKnown(0.87f, "Encoding MP4"))
        assertFalse(exportEtaIsKnown(0.99f, "Encoding MP4"))
        assertFalse(exportEtaIsKnown(0.99f, "Finalizing output"))
        assertFalse(exportEtaIsKnown(0.99f, "Verifying output"))
    }
}
