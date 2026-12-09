package com.example.timeline.media

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import java.io.Closeable

/** Coordinates app-owned codec-heavy work. A lease is held until Transformer cancellation/cleanup returns. */
internal object MediaResourceCoordinator {
    interface PreviewParticipant {
        suspend fun suspendForMediaOperation()
        suspend fun resumeAfterMediaOperation()
    }

    class Lease internal constructor(private val releaseAction: suspend () -> Unit) {
        private var released = false
        suspend fun release() {
            if (released) return
            released = true
            withContext(NonCancellable) { releaseAction() }
        }
    }

    private val resourceMutex = Mutex()
    private val exportOrderMutex = Mutex()
    private val stateLock = Any()
    private var exportPending = 0
    private var mediaOperationActive = false
    private var exportGate = CompletableDeferred<Unit>().apply { complete(Unit) }
    private val previewParticipants = LinkedHashSet<PreviewParticipant>()
    private var suspendedParticipants = emptyList<PreviewParticipant>()

    fun registerPreviewParticipant(participant: PreviewParticipant): Closeable {
        synchronized(stateLock) { previewParticipants += participant }
        return Closeable { synchronized(stateLock) { previewParticipants -= participant } }
    }

    suspend fun acquireExport(timeoutMs: Long = 90_000L): Lease {
        exportOrderMutex.lock()
        synchronized(stateLock) {
            if (exportPending++ == 0) exportGate = CompletableDeferred()
        }
        var locked = false
        try {
            withTimeout(timeoutMs) { resourceMutex.lock() }
            locked = true
            mediaOperationActive = true
            suspendPreviewIfNeeded()
            return Lease {
                try {
                    if (locked) resourceMutex.unlock()
                    locked = false
                    val resume = synchronized(stateLock) {
                        exportPending = (exportPending - 1).coerceAtLeast(0)
                        if (exportPending == 0) exportGate.complete(Unit)
                        exportPending == 0 && suspendedParticipants.isNotEmpty()
                    }
                    mediaOperationActive = false
                    if (resume) withTimeoutOrNull(5_000L) { resumePreview() }
                } finally {
                    exportOrderMutex.unlock()
                }
            }
        } catch (failure: Throwable) {
            if (locked) resourceMutex.unlock()
            val resume = synchronized(stateLock) {
                exportPending = (exportPending - 1).coerceAtLeast(0)
                if (exportPending == 0) exportGate.complete(Unit)
                exportPending == 0 && suspendedParticipants.isNotEmpty()
            }
            mediaOperationActive = false
            if (resume) withTimeoutOrNull(5_000L) { resumePreview() }
            exportOrderMutex.unlock()
            throw failure
        }
    }

    suspend fun acquireProxy(): Lease {
        while (true) {
            val gate = synchronized(stateLock) { exportGate }
            gate.await()
            val acquired = withTimeoutOrNull(15_000L) { resourceMutex.lock(); true } ?: continue
            if (!acquired) continue
            val exportNowPending = synchronized(stateLock) { exportPending > 0 || mediaOperationActive }
            if (exportNowPending) {
                resourceMutex.unlock()
                continue
            }
            synchronized(stateLock) { mediaOperationActive = true }
            try {
                suspendPreviewIfNeeded()
            } catch (failure: Throwable) {
                mediaOperationActive = false
                resourceMutex.unlock()
                throw failure
            }
            return Lease {
                resourceMutex.unlock()
                mediaOperationActive = false
                val shouldResume = synchronized(stateLock) { exportPending == 0 && suspendedParticipants.isNotEmpty() }
                if (shouldResume) withTimeoutOrNull(5_000L) { resumePreview() }
            }
        }
    }

    private suspend fun suspendPreviewIfNeeded() {
        val participants = synchronized(stateLock) {
            if (suspendedParticipants.isNotEmpty()) return
            previewParticipants.toList()
        }
        val suspended = mutableListOf<PreviewParticipant>()
        try {
            participants.forEach { participant ->
                participant.suspendForMediaOperation()
                suspended += participant
            }
            synchronized(stateLock) { suspendedParticipants = suspended }
        } catch (failure: Throwable) {
            suspended.asReversed().forEach { participant -> runCatching { participant.resumeAfterMediaOperation() } }
            throw failure
        }
    }

    private suspend fun resumePreview() {
        val suspended = synchronized(stateLock) {
            val snapshot = suspendedParticipants.asReversed()
            suspendedParticipants = emptyList()
            snapshot
        }
        var firstFailure: Throwable? = null
        suspended.forEach { participant ->
            try { participant.resumeAfterMediaOperation() } catch (failure: Throwable) {
                if (firstFailure == null) firstFailure = failure
            }
        }
        firstFailure?.let { throw it }
    }
}
