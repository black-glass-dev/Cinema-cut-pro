package com.example.timeline.media

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Gives each Transformer its own application looper; blocking cancel is never run on UI. */
internal class Media3TransformerLooper(name: String) : Closeable {
    private val thread = HandlerThread(name).apply { start() }
    val looper: Looper = thread.looper
    private val handler = Handler(looper)

    suspend fun <T> run(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        // Do not repost on cancellation. The queued operation must still run exactly once (for
        // example, a posted start/build must not race cancellation and leak a live Transformer).
        if (!handler.post {
                try {
                    continuation.resume(block())
                } catch (failure: Throwable) {
                    continuation.resumeWithException(failure)
                }
            }) {
            continuation.resumeWithException(IllegalStateException("Media3 Transformer looper is shutting down."))
        }
    }

    /** Blocking bridge only for non-main teardown callbacks such as callbackFlow.awaitClose. */
    fun runBlocking(timeoutMs: Long = 45_000L, block: () -> Unit): Boolean {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Transformer teardown must not block the main thread." }
        val done = CountDownLatch(1)
        val failure = arrayOfNulls<Throwable>(1)
        if (!handler.post {
                try { block() } catch (error: Throwable) { failure[0] = error } finally { done.countDown() }
            }) return false
        val finished = done.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (failure[0] != null) throw failure[0]!!
        return finished
    }

    fun post(block: () -> Unit) { handler.post(block) }

    override fun close() {
        thread.quitSafely()
    }
}
