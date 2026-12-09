package com.example.timeline.media

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaResourceCoordinatorTest {
    @Test
    fun proxyLeaseDefersExportAndExportWaitsForProxyTeardown() = runBlocking {
        val proxy = MediaResourceCoordinator.acquireProxy()
        val exportAcquired = CompletableDeferred<Unit>()
        val exportDone = CompletableDeferred<Unit>()
        val export = async {
            val lease = MediaResourceCoordinator.acquireExport()
            exportAcquired.complete(Unit)
            try { exportDone.await() } finally { lease.release() }
        }
        // Export acquisition waits for the current proxy's confirmed release.
        assertTrue(!exportAcquired.isCompleted)
        proxy.release()
        withTimeout(3_000) { exportAcquired.await() }
        exportDone.complete(Unit)
        withTimeout(3_000) { export.await() }
    }

    @Test
    fun exportSuspendsAndResumesAllRegisteredPreviewParticipantsOnce() = runBlocking {
        val events = mutableListOf<String>()
        val first = participant("first", events)
        val second = participant("second", events)
        val reg1 = MediaResourceCoordinator.registerPreviewParticipant(first)
        val reg2 = MediaResourceCoordinator.registerPreviewParticipant(second)
        try {
            val one = MediaResourceCoordinator.acquireExport()
            val two = MediaResourceCoordinator.acquireExport()
            one.release()
            assertEquals(listOf("suspend:first", "suspend:second"), events)
            two.release()
            assertEquals(listOf("suspend:first", "suspend:second", "resume:second", "resume:first"), events)
        } finally {
            reg2.close()
            reg1.close()
        }
    }

    private fun participant(id: String, events: MutableList<String>) = object : MediaResourceCoordinator.PreviewParticipant {
        override suspend fun suspendForMediaOperation() { events += "suspend:$id" }
        override suspend fun resumeAfterMediaOperation() { events += "resume:$id" }
    }
}
