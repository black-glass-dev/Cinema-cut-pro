package com.example.timeline.media

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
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
        val releaseExport = CompletableDeferred<Unit>()
        val export = async {
            val lease = MediaResourceCoordinator.acquireExport()
            exportAcquired.complete(Unit)
            try { releaseExport.await() } finally { lease.release() }
        }
        assertTrue(!exportAcquired.isCompleted)
        proxy.release() // Represents completion of proxy cancel/teardown.
        withTimeout(3_000) { exportAcquired.await() }
        releaseExport.complete(Unit)
        withTimeout(3_000) { export.await() }
    }

    @Test
    fun queuedExportsDeferProxyAndEachExclusiveOperationRestoresAllParticipants() = runBlocking {
        val events = mutableListOf<String>()
        val reg1 = MediaResourceCoordinator.registerPreviewParticipant(participant("first", events))
        val reg2 = MediaResourceCoordinator.registerPreviewParticipant(participant("second", events))
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        try {
            val first = async(start = CoroutineStart.UNDISPATCHED) {
                val lease = MediaResourceCoordinator.acquireExport()
                firstStarted.complete(Unit)
                try { releaseFirst.await() } finally { lease.release() }
            }
            withTimeout(3_000) { firstStarted.await() }
            val second = async(start = CoroutineStart.UNDISPATCHED) {
                val lease = MediaResourceCoordinator.acquireExport()
                secondStarted.complete(Unit)
                try { releaseSecond.await() } finally { lease.release() }
            }
            val proxyStarted = CompletableDeferred<Unit>()
            val proxy = async(start = CoroutineStart.UNDISPATCHED) {
                val lease = MediaResourceCoordinator.acquireProxy()
                proxyStarted.complete(Unit)
                lease.release()
            }
            releaseFirst.complete(Unit)
            withTimeout(3_000) { secondStarted.await() }
            assertTrue(!proxyStarted.isCompleted)
            releaseSecond.complete(Unit)
            withTimeout(3_000) { first.await(); second.await(); proxy.await() }
            assertEquals(
                listOf(
                    "suspend:first", "suspend:second", "resume:second", "resume:first",
                    "suspend:first", "suspend:second", "resume:second", "resume:first"
                ),
                events
            )
        } finally {
            reg2.close()
            reg1.close()
        }
    }

    @Test
    fun concurrentProxyJobsAreSerializedUntilFirstTeardownCompletes() = runBlocking {
        val firstLease = MediaResourceCoordinator.acquireProxy()
        val secondAcquired = CompletableDeferred<Unit>()
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            val lease = MediaResourceCoordinator.acquireProxy()
            secondAcquired.complete(Unit)
            lease.release()
        }
        assertTrue(!secondAcquired.isCompleted)
        firstLease.release()
        withTimeout(3_000) { secondAcquired.await(); second.await() }
    }

    @Test
    fun cancelledQueuedExportDoesNotStrandProxyGateOrResourceMutex() = runBlocking {
        val firstLease = MediaResourceCoordinator.acquireExport()
        val queuedExport = async(start = CoroutineStart.UNDISPATCHED) {
            MediaResourceCoordinator.acquireExport()
        }
        queuedExport.cancelAndJoin()
        firstLease.release()
        val proxy = withTimeout(3_000) { MediaResourceCoordinator.acquireProxy() }
        proxy.release()
    }

    @Test
    fun failedPreviewSuspensionRollsBackAndDoesNotLeakExportLease() = runBlocking {
        var resumed = 0
        val registration = MediaResourceCoordinator.registerPreviewParticipant(object : MediaResourceCoordinator.PreviewParticipant {
            override suspend fun suspendForMediaOperation() { error("test suspension failure") }
            override suspend fun resumeAfterMediaOperation() { resumed++ }
        })
        try {
            val failure = runCatching { MediaResourceCoordinator.acquireExport() }.exceptionOrNull()
            assertEquals("test suspension failure", failure?.message)
            assertEquals(0, resumed)
            registration.close()
            val lease = withTimeout(3_000) { MediaResourceCoordinator.acquireExport() }
            lease.release()
        } finally {
            registration.close()
        }
    }

    private fun participant(id: String, events: MutableList<String>) = object : MediaResourceCoordinator.PreviewParticipant {
        override suspend fun suspendForMediaOperation() { events += "suspend:$id" }
        override suspend fun resumeAfterMediaOperation() { events += "resume:$id" }
    }
}
