package com.example.exportspike

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLES30
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.timeline.media.NativeColorEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNoException
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer

/**
 * Non-production, manually-run device experiment. This test is not used by normal export.
 * A skipped test means the device cannot provide the queried 10-bit surface path; it is not a pass.
 */
@RunWith(AndroidJUnit4::class)
class SdrMain10EglCodecSpikeTest {
    private companion object { const val EGL_OPENGL_ES3_BIT_KHR = 0x0040 }
    @Test fun syntheticSdrRampThroughQueriedMain10SurfaceEncoder() { runExperiment(main10 = true) }

    @Test fun pairedEightBitControlUsesTheSameEglEncodeDecodePath() {
        val tenBit = runExperiment(main10 = true)
        val eightBit = runExperiment(main10 = false)
        assertEquals("Paired arms must sample identical ramp reference points", tenBit.referenceValues, eightBit.referenceValues)
        assertEquals("Paired arms must sample identical patch locations", tenBit.patchValues.size, eightBit.patchValues.size)
        Log.i("SdrMain10Spike", "paired comparison: Main10Decoded=${tenBit.rampValues} Main8ControlDecoded=${eightBit.rampValues} Main10MaxError=${tenBit.rampMaxError} Main8MaxError=${eightBit.rampMaxError} Main10Unique=${tenBit.uniqueRampSamples} Main8Unique=${eightBit.uniqueRampSamples} patchLumaMain10=${tenBit.patchValues} patchLumaMain8=${eightBit.patchValues}; codec compression and quantization differ; no dither assumption")
    }

    private fun runExperiment(main10: Boolean): DecodedMeasurements {
        val tag = if (main10) "SdrMain10Spike" else "SdrMain8Control"
        val profile = if (main10) MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 else MediaCodecInfo.CodecProfileLevel.HEVCProfileMain
        val expectedDepth = if (main10) 10 else 8
        val width = 320
        val height = 240
        val fps = 24
        val codec = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            info.isEncoder && runCatching {
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                    caps.profileLevels.any { it.profile == profile } &&
                    caps.videoCapabilities?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
            }.getOrDefault(false)
        }
        assumeTrue("No queried HEVC ${if (main10) "Main10" else "Main 8-bit"} surface encoder supports ${width}x${height}@${fps}.", codec != null)
        val selected = requireNotNull(codec)
        val capabilities = selected.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
        Log.i(tag, "advertised codec=${selected.name} profileLevels=${capabilities.profileLevels.joinToString { "${it.profile}:${it.level}" }} surfaceInput=true sizeRate=${capabilities.videoCapabilities?.areSizeAndRateSupported(width, height, fps.toDouble()) == true}")

        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "sdr-${if (main10) "main10" else "main8-control"}-egl-spike.mp4")
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext = EGL14.EGL_NO_CONTEXT
        var eglSurface = EGL14.EGL_NO_SURFACE
        var encoderSurface: android.view.Surface? = null
        var muxerStarted = false
        var track = -1
        var eosReached = false
        val info = MediaCodec.BufferInfo()
        var sampleCount = 0
        var finalMeasurement: DecodedMeasurements? = null
        try {
            output.delete()
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_PROFILE, profile)
                setInteger(MediaFormat.KEY_BIT_RATE, 1_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            }
            Log.i(tag, "requested=$format")
            val activeEncoder = MediaCodec.createByCodecName(selected.name)
            encoder = activeEncoder
            val inputSurface = try {
                activeEncoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                activeEncoder.createInputSurface().also { created -> encoderSurface = created; activeEncoder.start() }
            } catch (unsupported: Exception) {
                assumeNoException("Queried encoder rejected Main10 SDR surface configuration: ${selected.name}", unsupported)
                error("unreachable after assumption")
            }
            Log.i(tag, "createdEncoderInputSurface=$inputSurface colorFormat=${MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface}")
            val activeMuxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer

            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            eglDisplay = display
            val versions = IntArray(2)
            assumeTrue("EGL display/init unavailable", display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, versions, 0, versions, 1))
            val configs = arrayOfNulls<android.opengl.EGLConfig>(32)
            val count = IntArray(1)
            val attrs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_RED_SIZE, expectedDepth, EGL14.EGL_GREEN_SIZE, expectedDepth, EGL14.EGL_BLUE_SIZE, expectedDepth,
                EGL14.EGL_ALPHA_SIZE, 2, EGL14.EGL_NONE
            )
            assumeTrue("No EGL window config with at least 10-bit RGB channels", EGL14.eglChooseConfig(display, attrs, 0, configs, 0, configs.size, count, 0) && count[0] > 0)
            val config = requireNotNull(configs[0])
            val actualBits = intArrayOf(EGL14.EGL_RED_SIZE, EGL14.EGL_GREEN_SIZE, EGL14.EGL_BLUE_SIZE, EGL14.EGL_ALPHA_SIZE).map { attr ->
                val value = IntArray(1)
                check(EGL14.eglGetConfigAttrib(display, config, attr, value, 0))
                value[0]
            }
            assumeTrue("Chosen EGL channel bits are below required RGB${expectedDepth}: $actualBits", actualBits.take(3).all { it >= expectedDepth })
            Log.i(tag, "EGL arm=${if (main10) "Main10" else "8-bit control"} version=${versions[0]}.${versions[1]} configRGBAbits=$actualBits requestedRGB${expectedDepth}=true")
            val contextAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttrs, 0)
            assumeTrue("EGL context creation failed", eglContext != EGL14.EGL_NO_CONTEXT)
            eglSurface = EGL14.eglCreateWindowSurface(display, config, inputSurface, intArrayOf(EGL14.EGL_NONE), 0)
            assumeTrue("EGL window surface incompatible with encoder input surface", eglSurface != EGL14.EGL_NO_SURFACE)
            check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext))
            val program = createProgram()
            GLES20.glUseProgram(program)
            val position = GLES20.glGetAttribLocation(program, "aPosition")
            val widthUniform = GLES20.glGetUniformLocation(program, "uWidth")
            val heightUniform = GLES20.glGetUniformLocation(program, "uHeight")
            GLES20.glUniform1f(widthUniform, width.toFloat())
            GLES20.glUniform1f(heightUniform, height.toFloat())
            val vertices = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            val vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(vertices).apply { position(0) }
            GLES20.glViewport(0, 0, width, height)
            var observedEglDistinctRedLevels: Int? = null
            for (frame in 0 until fps * 2) {
                GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                GLES20.glEnableVertexAttribArray(position)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                if (frame == 0) {
                    observedEglDistinctRedLevels = if (main10) readRgb10DistinctRedLevels(width, height) else readRgb8DistinctRedLevels(width, height)
                    Log.i(tag, "EGL input readback arm=${if (main10) "10-bit" else "8-bit control"} distinct horizontal red levels=${observedEglDistinctRedLevels ?: "unavailable"}")
                    if (observedEglDistinctRedLevels != null) {
                        if (main10) check(observedEglDistinctRedLevels > 256) { "10-bit EGL readback shows at most 8-bit levels: $observedEglDistinctRedLevels" }
                        else check(observedEglDistinctRedLevels <= 256) { "8-bit EGL control unexpectedly exceeds 256 code levels: $observedEglDistinctRedLevels" }
                    }
                }
                EGLExt.eglPresentationTimeANDROID(display, eglSurface, frame * 1_000_000_000L / fps)
                check(EGL14.eglSwapBuffers(display, eglSurface))
                sampleCount += drainEncoder(activeEncoder, activeMuxer, info, { idx -> track = idx }, { muxerStarted = true }, { muxerStarted }, { eosReached = true }, { track })
            }
            activeEncoder.signalEndOfInputStream()
            val deadline = System.nanoTime() + 8_000_000_000L
            while (System.nanoTime() < deadline) {
                val drained = drainEncoder(activeEncoder, activeMuxer, info, { idx -> track = idx }, { muxerStarted = true }, { muxerStarted }, { eosReached = true }, { track })
                sampleCount += drained
                if (eosReached) break
            }
            check(eosReached) { "Timed out waiting for encoder end-of-stream" }
            check(muxerStarted && sampleCount > 0) { "Encoder produced no muxed video samples" }
            activeMuxer.stop()
            activeMuxer.release()
            muxer = null
            activeEncoder.stop()
            activeEncoder.release()
            encoder = null

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(output.absolutePath)
                val video = (0 until extractor.trackCount).map(extractor::getTrackFormat).first { it.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_VIDEO_HEVC }
                Log.i(tag, "observedOutput=$video sampleCount=$sampleCount fileBytes=${output.length()}")
            } finally { extractor.release() }
            check(NativeColorEngine.isAvailable) { "Native output probe unavailable; cannot inspect SPS depth" }
            val probe = NativeColorEngine.nativeProbeFile(output.absolutePath)?.let(::JSONObject)
                ?: error("Native output probe returned no result")
            Log.i(tag, "nativeSpsAndColorProbe=$probe")
            val expectedProfileIdc = if (main10) 2 else 1
            check(probe.optInt("codecProfileIdc") == expectedProfileIdc) {
                "Output SPS profile IDC ${probe.optInt("codecProfileIdc")} does not match requested ${if (main10) "Main10" else "Main"}: $probe"
            }
            check(probe.optInt("spsLumaDepth") == expectedDepth && probe.optInt("spsChromaDepth") == expectedDepth) {
                "Output SPS is not independently confirmed ${expectedDepth}/${expectedDepth}: $probe"
            }
            check(probe.optInt("primaries") == 1 && probe.optInt("transfer") == 1 &&
                probe.optInt("matrix") == 1 && probe.optInt("range") == 1) {
                "Encoded stream does not retain requested SDR BT.709 limited-range metadata: $probe"
            }
            check(!probe.optBoolean("masteringDisplay", false) && probe.optInt("maxCll", 0) == 0) {
                "Unexpected HDR metadata on SDR experiment output: $probe"
            }
            val decoded = decodeRampAndPatches(output, expectedDepth)
            finalMeasurement = decoded
            check(decoded.rampMaxError <= 24) { "Decoded luma ramp differs from limited-range reference by ${decoded.rampMaxError} codes: ${decoded.rampValues}" }
            check(decoded.uniqueRampSamples >= 8) { "Decoded ramp has too few distinct values: ${decoded.rampValues}" }
            Log.i(tag, "precision evidence arm=${if (main10) "Main10 candidate" else "paired Main 8-bit control"}: EGL.configRGBAbits=$actualBits EGL.inputReadbackDistinctRed=${observedEglDistinctRedLevels ?: "unavailable"}; codecInput=surface (no directly measurable bit depth); SPS.luma=${probe.optInt("spsLumaDepth")} SPS.chroma=${probe.optInt("spsChromaDepth")}; decoder.imageFormat=${decoded.imageFormat} decoder.YPlaneBits=${decoded.planeBits}; decodedRamp8bit=${decoded.rampValues} reference8bit=${decoded.referenceValues} maxError=${decoded.rampMaxError} unique=${decoded.uniqueRampSamples}; decodedPatchY8bit=${decoded.patchValues}; normalized range=limited 16..235; dithering=not assumed or measured; compression=lossy HEVC 4:2:0, affects all values and chroma patches; SPS/input config does not prove grading-path precision")
        } catch (unsupported: UnsupportedOperationException) {
            assumeNoException("Codec/EGL configuration unsupported on this device", unsupported)
        } finally {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            encoderSurface?.release()
            encoderSurface = null
            runCatching { encoder?.stop() }
            encoder?.release()
            runCatching { muxer?.stop() }
            muxer?.release()
            output.delete()
        }
        return requireNotNull(finalMeasurement) { "Experiment completed without decoded-pixel measurements" }
    }

    private fun readRgb8DistinctRedLevels(width: Int, height: Int): Int? {
        var err = GLES20.glGetError(); var attempts = 0
        while (err != GLES20.GL_NO_ERROR && attempts++ < 8) err = GLES20.glGetError()
        if (err != GLES20.GL_NO_ERROR) return null
        val rgba = ByteBuffer.allocateDirect(width * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, height / 2, width, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba)
        if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return null
        return (0 until width).map { rgba.get(it * 4).toInt() and 255 }.toSet().size
    }

    private data class DecodedMeasurements(val imageFormat: Int, val planeBits: String, val rampValues: List<Int>, val referenceValues: List<Int>, val rampMaxError: Int, val uniqueRampSamples: Int, val patchValues: List<Int>)

    private fun decodeRampAndPatches(file: File, expectedDepth: Int): DecodedMeasurements {
        val extractor = MediaExtractor(); var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_VIDEO_HEVC }
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC); codec = decoder
            decoder.configure(extractor.getTrackFormat(track), null, null, 0); decoder.start()
            val info = MediaCodec.BufferInfo(); var inputDone = false; val deadline = System.nanoTime() + 15_000_000_000L
            while (System.nanoTime() < deadline) {
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(10_000)
                    if (i >= 0) { val b = requireNotNull(decoder.getInputBuffer(i)); b.clear(); val n = extractor.readSampleData(b, 0)
                        if (n < 0) { decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { decoder.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() } }
                }
                when (val o = decoder.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    else -> if (o >= 0) {
                        if (info.size > 0) decoder.getOutputImage(o)?.let { image ->
                            try {
                                val plane = image.planes[0]; val buf = plane.buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                                val ten = image.format == android.graphics.ImageFormat.YCBCR_P010
                                val row = image.cropRect.top + image.cropRect.height() / 2
                                fun yAt(x: Int, y: Int = row): Int { val off = y * plane.rowStride + x * plane.pixelStride
                                    val raw = if (ten) ((buf.getShort(off).toInt() and 0xffff) ushr 6) else (buf.get(off).toInt() and 255)
                                    return (if (ten) 16f + (raw - 64) * 219f / 876f else raw.toFloat()).toInt().coerceIn(0,255) }
                                val ramp = (1..9).map { yAt(image.cropRect.left + image.cropRect.width() * it / 10) }
                                val ref = (1..9).map { step -> val x=step/10f; (16f+219f*(0.2126f*x+0.7152f*.25f+0.0722f*.5f)).toInt() }
                                val patches = listOf(.05f,.20f,.37f).map { fraction -> yAt(image.cropRect.left + image.cropRect.width() / 2, image.cropRect.top + (image.cropRect.height() * fraction).toInt()) }
                                val planePrecision = when {
                                    ten -> "10-bit P010 plane"
                                    expectedDepth == 8 && image.format == android.graphics.ImageFormat.YUV_420_888 -> "8-bit YUV_420_888 control plane"
                                    else -> "unknown (${image.format}); byte-plane values are not evidence of decoder precision"
                                }
                                return DecodedMeasurements(image.format, planePrecision, ramp, ref, ramp.zip(ref).maxOf { kotlin.math.abs(it.first-it.second) }, ramp.distinct().size, patches)
                            } finally { image.close() }
                        }
                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; decoder.releaseOutputBuffer(o,false); if (eos) break
                    }
                }
            }
            error("Decoder produced no image-plane frame before timeout")
        } finally { extractor.release(); runCatching { codec?.stop() }; codec?.release() }
    }

    /** Reads actual 10:10:10:2 window-buffer samples when the GLES implementation permits it. */
    private fun readRgb10DistinctRedLevels(width: Int, height: Int): Int? {
        var priorError = GLES30.glGetError()
        var attempts = 0
        while (priorError != GLES30.GL_NO_ERROR && attempts++ < 8) priorError = GLES30.glGetError()
        if (priorError != GLES30.GL_NO_ERROR) return null
        val packed = ByteBuffer.allocateDirect(width * Int.SIZE_BYTES).order(ByteOrder.nativeOrder()).asIntBuffer()
        GLES30.glReadPixels(0, height / 2, width, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_INT_2_10_10_10_REV, packed)
        if (GLES30.glGetError() != GLES30.GL_NO_ERROR) return null
        val redLevels = HashSet<Int>()
        for (i in 0 until width) redLevels += packed.get(i) and 0x3ff
        return redLevels.size
    }

    private fun createProgram(): Int {
        val vertex = "attribute vec2 aPosition; void main(){ gl_Position=vec4(aPosition,0.0,1.0); }"
        val fragment = "precision highp float; uniform float uWidth; uniform float uHeight; void main(){ float x=gl_FragCoord.x/uWidth; float y=gl_FragCoord.y/uHeight; if(y<0.15) gl_FragColor=vec4(1.0,0.0,0.0,1.0); else if(y<0.30) gl_FragColor=vec4(0.0,1.0,0.0,1.0); else if(y<0.45) gl_FragColor=vec4(0.0,0.0,1.0,1.0); else gl_FragColor=vec4(x,0.25,0.5,1.0); }"
        fun shader(type: Int, source: String): Int = GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, source); GLES20.glCompileShader(it)
            val ok = IntArray(1); GLES20.glGetShaderiv(it, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(it) }
        }
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(program)
        val linked = IntArray(1); GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(program) }
        return program
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        setTrack: (Int) -> Unit,
        started: () -> Unit,
        isStarted: () -> Boolean,
        onEos: () -> Unit,
        trackIndex: () -> Int,
    ): Int {
        var written = 0
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 10_000)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> return written
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val format = codec.outputFormat
                    Log.i("SdrMain10Spike", "encoderOutputFormat=$format")
                    setTrack(muxer.addTrack(format))
                    muxer.start()
                    started()
                }
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        check(isStarted()) { "Sample arrived before muxer format" }
                        requireNotNull(buffer).position(info.offset).limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndex(), buffer, info)
                        written++
                    }
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(index, false)
                    if (eos) { onEos(); return written }
                }
            }
        }
    }
}
