package com.example.timeline.engine.preview

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import android.view.TextureView
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.click
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.MainActivity
import com.example.model.adjustments.AdjustmentStack
import com.example.model.adjustments.TargetType
import com.example.model.adjustments.Vector3
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.model.colorgrade.ColorWheelParams
import com.example.timeline.core.transform.ClipTransform
import com.example.ui.colorgrade.ColorControlSlider
import com.example.ui.colorgrade.ColorWheelControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Screen-level preview regression: real Media3 + PlayerViewContainer TextureView and the actual
 * grading slider/wheel composables, driven with generated non-black H.264. Checks both the
 * TextureView buffer and a PixelCopy of the complete Activity window concurrently with gestures,
 * so an overlay/shutter above the video is observable during pointer movement. The 25 ms sampling
 * cadence cannot prove absence of sub-cadence flashes; every observed black sample fails.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class Media3PreviewSurfaceBlackFlashTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun sliderTrackTapChangesValueAndClosesGesture() {
        var value = 0f
        var starts = 0
        var ends = 0
        compose.setContent {
            MaterialTheme {
                ColorControlSlider(
                    label = "Tap test",
                    value = value,
                    range = -1f..1f,
                    onValueChange = { value = it },
                    onReset = { value = 0f },
                    onDragStart = { starts++ },
                    onDragEnd = { ends++ },
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            }
        }
        val sliderNode = compose.onNodeWithContentDescription("Tap test slider")
        val sliderBounds = sliderNode.fetchSemanticsNode().boundsInRoot
        sliderNode.performTouchInput {
            click(Offset(sliderBounds.width * 0.75f, sliderBounds.height / 2f))
        }
        compose.runOnIdle {
            assertEquals(0.5f, value, 0.06f)
            assertEquals(1, starts)
            assertEquals(1, ends)
        }
    }

    @Test fun gradeDragsOnPausedAndPlayingPreviewNeverShutterAndLatestExposureAppears() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clip = withContext(Dispatchers.IO) { makeNonBlackAvcClip(context.cacheDir) }
        val engine = withContext(Dispatchers.Main) { Media3FallbackPreviewEngine(context) }
        val sliderEvents = AtomicInteger(0)
        val wheelEvents = AtomicInteger(0)
        try {
            withContext(Dispatchers.Main) {
                engine.setColorGradePreviewMode(true)
                engine.setSource(PreviewMediaSource(android.net.Uri.fromFile(clip).toString(), "video/mp4"), evaluatedParams = VideoAdjustmentParams.default())
                engine.exoPlayer.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
                engine.play()
            }
            compose.setContent {
                var exposure by remember { mutableFloatStateOf(0f) }
                var params by remember { mutableStateOf(VideoAdjustmentParams.default()) }
                var lift by remember { mutableStateOf(ColorWheelParams()) }
                MaterialTheme {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().height(220.dp).then(Modifier.testTag("actual-preview"))) {
                            PlayerViewContainer(
                                previewEngine = engine,
                                clipTransform = ClipTransform.defaultTransform(),
                                clipAdjustments = AdjustmentStack("preview-test", TargetType.CLIP, "fixture"),
                                projectWidth = 160,
                                projectHeight = 90,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        ColorControlSlider(
                            label = "Exposure", value = exposure, range = -2f..2f,
                            onValueChange = { value ->
                                exposure = value
                                params = params.copy(exposureStops = value)
                                sliderEvents.incrementAndGet()
                                engine.updatePreviewGrade(params)
                            },
                            onReset = {
                                exposure = 0f
                                params = params.copy(exposureStops = 0f)
                                engine.updatePreviewGrade(params)
                            }
                        )
                        ColorWheelControl(
                            title = "Lift",
                            params = lift,
                            onVectorChange = { r, g, b ->
                                wheelEvents.incrementAndGet()
                                lift = ColorWheelParams(r, g, b, lift.luma)
                                params = params.copy(lift = Vector3(r, g, b))
                                engine.updatePreviewGrade(params)
                            },
                            onLumaChange = { l ->
                                lift = lift.copy(luma = l)
                                engine.updatePreviewGrade(params)
                            },
                            onReset = {
                                lift = ColorWheelParams()
                                params = params.copy(lift = Vector3.ZERO)
                                engine.updatePreviewGrade(params)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("lift-wheel-panel")
                        )
                        Button(onClick = { if (engine.isPlaying) engine.pause() else engine.play() }, modifier = Modifier.testTag("toggle-play")) {
                            Text("Toggle playback")
                        }
                    }
                }
            }
            compose.waitUntil(20_000) {
                engine.firstFrameRendered.value && compose.runOnUiThread { findTexture(compose.activity.window.decorView) != null }
            }
            val textureBefore = requireNotNull(compose.runOnUiThread { findTexture(compose.activity.window.decorView) }) {
                "PlayerView TextureView not attached"
            }
            val initial = withContext(Dispatchers.Main) { displayedCenter(textureBefore) }
            assertTrue("generated fixture did not render a visible non-black frame: $initial", !isBlack(initial))
            withContext(Dispatchers.Main) { engine.pause() }
            compose.waitUntil(5_000) { !engine.isPlaying }

            var textureBlackSamples = 0
            var windowBlackSamples = 0
            var sampleCount = 0
            suspend fun observe(count: Int) {
                repeat(count) {
                    delay(25)
                    val (texturePixel, windowPixel) = withContext(Dispatchers.Main) {
                        displayedCenter(textureBefore) to displayedWindowPixel(compose.activity, textureBefore)
                    }
                    sampleCount++
                    if (isBlack(texturePixel)) textureBlackSamples++
                    if (isBlack(windowPixel)) windowBlackSamples++
                    assertTrue("TextureView showed black during grade gesture at sample $sampleCount/$texturePixel", !isBlack(texturePixel))
                    assertTrue("composited Activity window showed black over preview at sample $sampleCount/$windowPixel", !isBlack(windowPixel))
                }
            }
            val slider = compose.onNodeWithContentDescription("Exposure slider")
            slider.assertIsDisplayed()
            val seeksBeforePausedGesture = engine.playbackMetrics.value.previewSeeks
            // PixelCopy is issued continuously on a background sampler while Compose dispatches
            // pointer motion. The prior post-gesture-only samples could miss flashes during drag.
            suspend fun beginConcurrentSampling(): Job {
                val parentContext = currentCoroutineContext()
                return CoroutineScope(parentContext).launch(Dispatchers.IO) {
                while (isActive) {
                    val pixels = withContext(Dispatchers.Main) {
                        displayedCenter(textureBefore) to displayedWindowPixel(compose.activity, textureBefore)
                    }
                    sampleCount++
                    if (isBlack(pixels.first)) textureBlackSamples++
                    if (isBlack(pixels.second)) windowBlackSamples++
                    assertTrue("TextureView black during pointer gesture: $pixels", !isBlack(pixels.first))
                    assertTrue("composited window black during pointer gesture: $pixels", !isBlack(pixels.second))
                    delay(25)
                }
                }
            }
            // Real pointer drags cross neutral repeatedly while the whole-window sampler runs.
            val pausedGestureSampler = beginConcurrentSampling()
            repeat(8) { i ->
                slider.performTouchInput {
                    val cy = centerY
                    val x0 = width * 0.5f
                    val x1 = width * if (i % 2 == 0) 0.72f else 0.28f
                    val start = androidx.compose.ui.geometry.Offset(x0, cy)
                    down(start)
                    moveTo(androidx.compose.ui.geometry.Offset(x1, cy), delayMillis = 100)
                    up()
                }
            }
            // Touch the actual wheel canvas near its edge and return to the center reset zone.
            val wheel = compose.onNodeWithContentDescription("Lift color wheel")
            wheel.performScrollTo()
            wheel.assertIsDisplayed()
            wheel.performTouchInput {
                down(androidx.compose.ui.geometry.Offset(centerX, centerY))
                moveTo(androidx.compose.ui.geometry.Offset(centerX + width * .28f, centerY - height * .12f), delayMillis = 120)
                up()
            }
            wheel.performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, centerY)) }
            // Set a known latest value through the slider's accessibility action after pointer drags.
            slider.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { action ->
                assertTrue("SetProgress rejected final exposure", action(1f))
            }
            pausedGestureSampler.cancelAndJoin()
            observe(8)
            val finalPaused = withContext(Dispatchers.Main) { displayedCenter(textureBefore) }
            assertTrue("latest paused grade did not change displayed green channel: initial=$initial final=$finalPaused", android.graphics.Color.green(finalPaused) > android.graphics.Color.green(initial) + 24)
            assertTrue("no paused samples were recorded", sampleCount > 0)

            assertEquals("paused grading must redraw without changing playhead via seek", seeksBeforePausedGesture, engine.playbackMetrics.value.previewSeeks)
            assertTrue("paused grade must issue Media3 REDRAW requests", engine.playbackMetrics.value.pausedGradeRedrawRequests > 0L)
            val pausedTextureBlackSamples = textureBlackSamples
            val pausedWindowBlackSamples = windowBlackSamples
            val pausedSampleCount = sampleCount
            withContext(Dispatchers.Main) { engine.play() }
            compose.waitUntil(5_000) { engine.isPlaying }
            val playingGestureSampler = beginConcurrentSampling()
            repeat(8) { i ->
                slider.performTouchInput {
                    down(androidx.compose.ui.geometry.Offset(width * .5f, centerY))
                    moveTo(androidx.compose.ui.geometry.Offset(width * if (i % 2 == 0) .70f else .30f, centerY), delayMillis = 80)
                    up()
                }
            }
            slider.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { action ->
                assertTrue("SetProgress rejected final playing exposure", action(1f))
            }
            playingGestureSampler.cancelAndJoin()
            observe(12)
            val finalPlaying = withContext(Dispatchers.Main) { displayedCenter(textureBefore) }
            assertTrue("latest playing grade did not reach displayed surface: $finalPlaying", android.graphics.Color.green(finalPlaying) > android.graphics.Color.green(initial) + 24)
            val playingSamples = sampleCount - pausedSampleCount
            assertTrue("no playing samples were recorded", playingSamples > 0)
            val sameTexture = compose.runOnUiThread { findTexture(compose.activity.window.decorView) }
            assertSame("ordinary grading disposed/replaced the displayed TextureView", textureBefore, sameTexture)

            val metrics = engine.playbackMetrics.value
            android.util.Log.i("PreviewSurfaceRegression", "Diag engine=MEDIA3_FALLBACK sliderEvents=${sliderEvents.get()} wheelEvents=${wheelEvents.get()} seeks=${metrics.previewSeeks} pausedRedraws=${metrics.pausedGradeRedrawRequests} prepares=${metrics.previewPrepares} firstFrameCallbacks=${metrics.firstFrameCallbacks} effectGraphInstalls=${metrics.effectGraphInstalls} playerViews=${metrics.playerViewAttachments} playerViewReleases=${metrics.playerViewReleases} textureBlackSamples=$textureBlackSamples windowBlackSamples=$windowBlackSamples sampleCount=$sampleCount pausedTextureBlack=$pausedTextureBlackSamples pausedWindowBlack=$pausedWindowBlackSamples pausedSamples=$pausedSampleCount playingSamples=$playingSamples initial=$initial finalPaused=$finalPaused finalPlaying=$finalPlaying samplingIntervalMs=25 wholeWindowCapture=PixelCopy")
            assertTrue("fixture should prepare exactly once, got ${metrics.previewPrepares}", metrics.previewPrepares == 1L)
            assertEquals("effect graph should be installed once for the source", 1L, metrics.effectGraphInstalls)
            assertTrue("real slider/wheel callbacks were not exercised", sliderEvents.get() >= 16 && wheelEvents.get() >= 2)
            assertTrue("no first frame callback recorded", metrics.firstFrameCallbacks >= 1L)
            assertTrue("preview backend unexpectedly switched", engine.engineType == PreviewEngineType.MEDIA3_FALLBACK)
        } finally {
            withContext(Dispatchers.Main) { engine.pause(); engine.release() }
            clip.delete()
        }
    }

    private fun displayedCenter(texture: TextureView): Int {
        val bitmap = texture.getBitmap(48, 27) ?: error("TextureView did not provide an actual displayed frame")
        val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        bitmap.recycle()
        return pixel
    }

    /** Capture actual composed window pixels at the preview center (includes views above TextureView). */
    private suspend fun displayedWindowPixel(activity: android.app.Activity, texture: TextureView): Int =
        suspendCancellableCoroutine { continuation ->
            val bitmap = android.graphics.Bitmap.createBitmap(
                activity.window.decorView.width.coerceAtLeast(1),
                activity.window.decorView.height.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val location = IntArray(2)
            texture.getLocationInWindow(location)
            val x = (location[0] + texture.width / 2).coerceIn(0, bitmap.width - 1)
            val y = (location[1] + texture.height / 2).coerceIn(0, bitmap.height - 1)
            PixelCopy.request(activity.window, bitmap, { result ->
                if (continuation.isActive) {
                    if (result == PixelCopy.SUCCESS) continuation.resume(bitmap.getPixel(x, y))
                    else continuation.resumeWith(Result.failure(AssertionError("PixelCopy(window) failed: $result")))
                }
                bitmap.recycle()
            }, Handler(Looper.getMainLooper()))
            continuation.invokeOnCancellation { bitmap.recycle() }
        }

    private fun isBlack(color: Int): Boolean =
        android.graphics.Color.red(color) * .2126f + android.graphics.Color.green(color) * .7152f + android.graphics.Color.blue(color) * .0722f < 18f

    private fun findTexture(view: android.view.View): TextureView? {
        if (view is TextureView) return view
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) findTexture(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun makeNonBlackAvcClip(directory: File): File {
        check(directory.exists() || directory.mkdirs())
        val output = File(directory, "preview-flash-${UUID.randomUUID()}.mp4")
        val width = 160
        val height = 90
        val fps = 30
        val codecInfo = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            info.isEncoder && runCatching {
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                    caps.videoCapabilities?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
            }.getOrDefault(false)
        } ?: error("Device has no queried AVC surface encoder for the non-black preview fixture")
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
        val codec = MediaCodec.createByCodecName(codecInfo.name)
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var track = -1
        val info = MediaCodec.BufferInfo()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val egl = EncoderEglSurface(inputSurface, width, height)
            try {
                repeat(fps * 3) { frame ->
                    egl.drawNonBlack()
                    EGLExt.eglPresentationTimeANDROID(egl.display, egl.surface, frame * 1_000_000_000L / fps)
                    check(EGL14.eglSwapBuffers(egl.display, egl.surface)) { "EGL swap failed while creating AVC fixture" }
                    drain(codec, muxer, info, { index -> track = muxer.addTrack(codec.outputFormat) ; check(index == track); muxer.start(); muxerStarted = true }, { muxerStarted }, { offset, size, pts, flags, buffer ->
                        val outputTrack = track
                        check(outputTrack >= 0)
                        info.set(offset, size, pts, flags)
                        buffer.position(offset); buffer.limit(offset + size)
                        if (size > 0 && flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(outputTrack, buffer, info)
                    })
                }
                codec.signalEndOfInputStream()
                val deadline = System.nanoTime() + 8_000_000_000L
                while (System.nanoTime() < deadline) {
                    val ended = drain(codec, muxer, info, { index -> track = muxer.addTrack(codec.outputFormat); check(index == track); muxer.start(); muxerStarted = true }, { muxerStarted }, { offset, size, pts, flags, buffer ->
                        val outputTrack = track
                        if (size > 0 && flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            info.set(offset, size, pts, flags); buffer.position(offset); buffer.limit(offset + size); muxer.writeSampleData(outputTrack, buffer, info)
                        }
                    })
                    if (ended) break
                }
            } finally { egl.close() }
            check(muxerStarted) { "AVC fixture encoder produced no muxable video" }
            muxer.stop()
            return output
        } catch (failure: Throwable) {
            output.delete()
            throw failure
        } finally {
            inputSurface?.release()
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.stop() }
            muxer?.release()
        }
    }

    private inline fun drain(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        onFormat: (Int) -> Unit,
        isMuxerStarted: () -> Boolean,
        write: (offset: Int, size: Int, pts: Long, flags: Int, buffer: ByteBuffer) -> Unit
    ): Boolean {
        var ended = false
        while (true) {
            when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return ended
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormat(0)
                else -> if (index >= 0) {
                    val buffer = requireNotNull(codec.getOutputBuffer(index))
                    if (info.size > 0 && isMuxerStarted()) write(info.offset, info.size, info.presentationTimeUs, info.flags, buffer)
                    ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(index, false)
                    if (ended) return true
                }
            }
        }
    }

    private class EncoderEglSurface(private val input: Surface, private val width: Int, private val height: Int) {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private val context: android.opengl.EGLContext
        val surface: android.opengl.EGLSurface
        init {
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1)) { "Could not initialize EGL for AVC fixture" }
            check(EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API))
            val attrs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE)
            val config = arrayOfNulls<android.opengl.EGLConfig>(1); val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, attrs, 0, config, 0, 1, count, 0) && count[0] > 0)
            context = EGL14.eglCreateContext(display, config[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            surface = EGL14.eglCreateWindowSurface(display, config[0], input, intArrayOf(EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT && surface != EGL14.EGL_NO_SURFACE)
            check(EGL14.eglMakeCurrent(display, surface, surface, context))
            GLES20.glViewport(0, 0, width, height)
        }
        fun drawNonBlack() {
            GLES20.glClearColor(.18f, .36f, .55f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }
        fun close() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context); EGL14.eglTerminate(display)
        }
    }
}
