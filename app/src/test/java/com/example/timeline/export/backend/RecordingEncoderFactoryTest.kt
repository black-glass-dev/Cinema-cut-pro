package com.example.timeline.export.backend

import androidx.media3.common.Format
import androidx.media3.transformer.Codec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RecordingEncoderFactoryTest {
    private val format = Format.Builder()
        .setSampleMimeType("video/hevc")
        .setWidth(1920)
        .setHeight(1080)
        .setFrameRate(30f)
        .build()

    @Test
    fun successfulReleaseUsesCachedNameAndNeverReadsCodecAfterRelease() {
        val fake = FakeCodec(format)
        val codec = createRecordingCodec(fake)
        codec.release()
        assertEquals(1, fake.nameReads)
        assertEquals(1, fake.releaseCalls)
    }

    @Test
    fun diagnosticLoggerFailureDoesNotBreakCreateOrSuccessfulRelease() {
        val fake = FakeCodec(format)
        val codec = createRecordingCodec(fake, record = { error("diagnostic sink failure") })
        codec.release()
        assertEquals(1, fake.releaseCalls)
        assertEquals(1, fake.nameReads)
    }

    @Test
    fun genuineDelegateReleaseFailureRemainsVisibleAndIsNotRetried() {
        val failure = IllegalStateException("delegate release failed")
        val fake = FakeCodec(format, releaseFailure = failure)
        val codec = createRecordingCodec(fake)
        val thrown = runCatching { codec.release() }.exceptionOrNull()
        assertSame(failure, thrown)
        // A second cleanup path is safe, but must not repeat a potentially partial native release.
        codec.release()
        assertEquals(1, fake.releaseCalls)
        assertEquals(1, fake.nameReads)
    }

    @Test
    fun repeatedReleaseFromCancellationCleanupIsIdempotentAndDoesNotQueryReleasedCodec() {
        val fake = FakeCodec(format)
        val codec = createRecordingCodec(fake)
        codec.release()
        codec.release()
        assertEquals(1, fake.releaseCalls)
        assertEquals(1, fake.nameReads)
        assertTrue(fake.released)
    }

    private fun createRecordingCodec(
        fake: FakeCodec,
        record: (String) -> Unit = {}
    ): Codec {
        val encoderFactory = object : Codec.EncoderFactory {
            override fun createForAudioEncoding(
                format: Format,
                logSessionId: android.media.metrics.LogSessionId?
            ): Codec = error("audio path not used in this test")

            override fun createForVideoEncoding(
                format: Format,
                logSessionId: android.media.metrics.LogSessionId?
            ): Codec = fake.codec
        }
        return RecordingEncoderFactory(encoderFactory, record)
            .createForVideoEncoding(format, null)
    }

    private class FakeCodec(private val format: Format, releaseFailure: Throwable? = null) {
        var released = false
            private set
        var nameReads = 0
            private set
        var releaseCalls = 0
            private set
        private val failure = releaseFailure

        val codec: Codec = Proxy.newProxyInstance(
            Codec::class.java.classLoader,
            arrayOf(Codec::class.java),
            InvocationHandler { proxy, method, args ->
                when (method.name) {
                    "getName" -> {
                        nameReads++
                        check(!released) { "codec name read after release" }
                        "fake.video.encoder"
                    }
                    "getConfigurationFormat" -> format
                    "release" -> {
                        releaseCalls++
                        released = true
                        failure?.let { throw it }
                        null
                    }
                    "toString" -> "FakeCodec"
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    else -> defaultValue(method.returnType)
                }
            }
        ) as Codec

        private fun defaultValue(type: Class<*>): Any? = when (type) {
            java.lang.Boolean.TYPE -> false
            java.lang.Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Float.TYPE -> 0f
            java.lang.Double.TYPE -> 0.0
            else -> null
        }
    }
}
