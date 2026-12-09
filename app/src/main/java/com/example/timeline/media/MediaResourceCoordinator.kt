package com.example.timeline.media

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/** Serializes app-owned codec-heavy work until Transformer/decoder teardown has returned. */
internal object MediaResourceCoordinator {
    interface PreviewParticipant {
        suspend fun suspendForMediaOperation()
        suspend fun resumeAfterMediaOperation()
    }

    class Lease internal constructor(private val releaseAction: suspend () -> Unit) {
        private val released = AtomicBoolean(false)
        suspend fun release() {
            if (!released.compareAndSet(false, true)) return
            withContext(NonCancellable) { releaseAction() }
        }
    }

    private val resourceMutex = Mutex()
    private val exportOrderMutex = Mutex()
    private val stateLock = Any()
    private var exportPending = 0
    private var exportGate = CompletableDeferred<Unit>().apply { complete(Unit) }
    private val previewParticipants = LinkedHashSet<PreviewParticipant>()
    private val suspendedParticipants = LinkedHashSet<PreviewParticipant>()

    fun registerPreviewParticipant(participant: PreviewParticipant): Closeable {
        synchronized(stateLock) { previewParticipants += participant }
        return Closeable { synchronized(stateLock) { previewParticipants -= participant } }
    }

    suspend fun acquireExport(timeoutMs: Long = 90_000L): Lease {
        // Announce before waiting for export ordering, so proxy work is deferred between jobs.
        synchronized(stateLock) {
            if (exportPending++ == 0) exportGate = CompletableDeferred()
        }
        var orderLocked = false
        var resourceLocked = false
        try {
            withTimeout(timeoutMs) { exportOrderMutex.lock() }
            orderLocked = true
            withTimeout(timeoutMs) { resourceMutex.lock() }
            resourceLocked = true
            suspendPreviewIfNeeded()
            return Lease {
                try {
                    val resume = synchronized(stateLock) {
                        exportPending == 1 && suspendedParticipants.isNotEmpty()
                    }
                    if (resume) withTimeoutOrNull(5_000L) { resumePreview() }
                    if (resourceLocked) resourceMutex.unlock()
                    resourceLocked = false
                    finishExportPending()
                } finally {
                    if (orderLocked) exportOrderMutex.unlock()
                    orderLocked = false
                }
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                if (resourceLocked) resourceMutex.unlock()
                val resume = finishExportPending()
                if (resume) withTimeoutOrNull(5_000L) { resumePreview() }
                if (orderLocked) exportOrderMutex.unlock()
            }
            throw failure
        }
    }

    /** Decrements the waiting-export count and opens the proxy gate only after the last export. */
    private fun finishExportPending(): Boolean = synchronized(stateLock) {
        exportPending = (exportPending - 1).coerceAtLeast(0)
        if (exportPending == 0) exportGate.complete(Unit)
        exportPending == 0 && suspendedParticipants.isNotEmpty()
    }

    suspend fun acquireProxy(): Lease {
        while (true) {
            val gate = synchronized(stateLock) { exportGate }
            gate.await()
            val acquired = withTimeoutOrNull(15_000L) { resourceMutex.lock(); true } ?: continue
            if (!acquired) continue
            if (synchronized(stateLock) { exportPending > 0 }) {
                resourceMutex.unlock()
                continue
            }
            try {
                suspendPreviewIfNeeded()
            } catch (failure: Throwable) {
                resourceMutex.unlock()
                throw failure
            }
            return Lease {
                val shouldResume = synchronized(stateLock) {
                    exportPending == 0 && suspendedParticipants.isNotEmpty()
                }
                if (shouldResume) withTimeoutOrNull(5_000L) { resumePreview() }
                resourceMutex.unlock()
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
            synchronized(stateLock) { suspendedParticipants.addAll(suspended) }
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                suspended.asReversed().forEach { participant ->
                    runCatching { participant.resumeAfterMediaOperation() }
                }
            }
            throw failure
        }
    }

    private suspend fun resumePreview() {
        val suspended = synchronized(stateLock) { suspendedParticipants.toList().asReversed() }
        suspended.forEach { participant ->
            try {
                participant.resumeAfterMediaOperation()
                synchronized(stateLock) { suspendedParticipants.remove(participant) }
            } catch (failure: Throwable) {
                // Keep failed restores registered so a later media-lease release can retry.
            }
        }
    }
}
