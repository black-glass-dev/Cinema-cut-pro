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

/** Gives each Transformer its own application looper so blocking cancel/teardown never blocks UI. */
internal class Media3TransformerLooper(name: String) : Closeable {
    private val thread = HandlerThread(name).apply { start() }
    val looper: Looper = thread.looper
    private val handler = Handler(looper)

    suspend fun <T> run(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        if (!handler.post {
                try {
                    val value = block()
                    if (completed.compareAndSet(false, true)) continuation.resume(value)
                } catch (failure: Throwable) {
                    if (completed.compareAndSet(false, true)) continuation.resumeWithException(failure)
                }
            }
        ) {
            if (completed.compareAndSet(false, true)) continuation.resumeWithException(IllegalStateException("Media3 Transformer looper is shutting down."))
        }
        continuation.invokeOnCancellation {
            if (completed.compareAndSet(false, true)) handler.post { runCatching(block) }
        }
    }

    /** Blocking bridge only for non-main teardown callbacks such as callbackFlow.awaitClose. */
    fun runBlocking(block: () -> Unit, timeoutMs: Long = 45_000L): Boolean {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Transformer teardown must not block the main thread." }
        val done = CountDownLatch(1)
        val failure = arrayOfNulls<Throwable>(1)
        if (!handler.post {
                try { block() } catch (error: Throwable) { failure[0] = error } finally { done.countDown() }
            }) return false
        val completed = done.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (failure[0] != null) throw failure[0]!!
        return completed
    }

    fun post(block: () -> Unit) { handler.post(block) }

    override fun close() {
        thread.quitSafely()
    }
}
