package com.example.timeline.export.backend

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.model.colorgrade.ColorGradeParams
import com.example.model.colorgrade.ColorGradeStack
import com.example.model.colorgrade.ColorGradeTarget
import com.example.timeline.core.ClipType
import com.example.timeline.core.ProjectFrameRatePreset
import com.example.timeline.core.ProjectSettings
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import com.example.timeline.export.model.ExportJob
import com.example.timeline.export.model.ExportSettings
import com.example.timeline.export.preset.SocialExportPresets
import com.example.timeline.media.AndroidMediaAnalyzer
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAssetType
import com.example.timeline.media.MediaMetadata
import com.example.timeline.media.NativeColorEngine
import com.example.timeline.media.VideoStreamInfo
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Device integration test of generated tagged 8-bit AVC through the actual analyzer,
 * project/export-plan builder, Media3 Transformer, mux, backend verifier and decoder.
 * This is instrumentation (not a Robolectric or verifier-only test); CI compiles it, while
 * execution requires a real Android codec/GLES device and is reported separately.
 */
@RunWith(AndroidJUnit4::class)
class Media3ExportEndToEndTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun generatedTaggedAvcExportsUngradedAndGradedAndReopensAsReadableVideo() = runBlocking {
        runTaggedExport(MediaFormat.MIMETYPE_VIDEO_AVC, com.example.timeline.export.model.ExportCodec.H264)
    }

    @Test fun generatedTaggedAvcWithEmbeddedAacPreservesAudioAndVideoTiming() = runBlocking {
        assumeTrue("SKIP: no AAC surface-independent encoder is advertised", MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_AUDIO_AAC) }.isSuccess
        })
        runTaggedExport(MediaFormat.MIMETYPE_VIDEO_AVC, com.example.timeline.export.model.ExportCodec.H264, includeAudio = true)
    }

    @Test fun generatedTaggedHevcMain8ExportsThroughRealBackendWhenSupported() = runBlocking {
        val supportsMain8 = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && runCatching {
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                    caps.profileLevels.any { it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain } &&
                    caps.videoCapabilities?.areSizeAndRateSupported(320, 240, 30.0) == true
            }.getOrDefault(false)
        }
        assumeTrue("SKIP: no queried HEVC Main (8-bit) surface encoder supports 320x240@30", supportsMain8)
        runTaggedExport(MediaFormat.MIMETYPE_VIDEO_HEVC, com.example.timeline.export.model.ExportCodec.H265)
    }

    private suspend fun runTaggedExport(sourceMime: String, exportCodec: com.example.timeline.export.model.ExportCodec, includeAudio: Boolean = false) {
        assumeTrue("Native stream color probe is needed for exact tagged-source evidence", NativeColorEngine.isAvailable)
        val width = 320
        val height = 240
        val fps = 30
        val fixture = File(context.cacheDir, "export-fixture-${UUID.randomUUID()}.mp4")
        val analyzer = AndroidMediaAnalyzer(context)
        val backend = Media3TransformerBackend(context)
        val outputDirectory = File(
            context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)
                ?: File(context.filesDir, android.os.Environment.DIRECTORY_MOVIES),
            ".cinema_cut_pro_staging"
        )
        assertTrue("Could not create app-owned staging directory", outputDirectory.mkdirs() || outputDirectory.isDirectory)
        val ungradedOutput = File(outputDirectory, "integration-${UUID.randomUUID()}-plain.mp4")
        val gradedOutput = File(outputDirectory, "integration-${UUID.randomUUID()}-grade.mp4")
        try {
            encodeTaggedFixture(fixture, width, height, fps, sourceMime)
            if (includeAudio) attachAacAudioTrack(fixture, durationUs = 1_000_000L)
            assertTrue("Generated fixture is empty", fixture.isFile && fixture.length() > 0)
            val initialAsset = MediaAsset(
                assetId = "fixture-${UUID.randomUUID()}", projectId = "integration-project",
                displayName = fixture.name, originalUriString = Uri.fromFile(fixture).toString(),
                persistedUriPermission = false, mimeType = "video/mp4", fileSizeBytes = fixture.length(),
                importedAt = System.currentTimeMillis(), modifiedAt = System.currentTimeMillis(),
                assetType = MediaAssetType.VIDEO,
                metadata = MediaMetadata(
                    durationUs = 0L, durationFramesInSourceRate = 0L, containerFormat = "mp4", bitrate = 0L,
                    width = 0, height = 0, rotationDegrees = 0, pixelAspectRatio = 1f,
                    videoStreams = emptyList(), audioStreams = emptyList(), hasVideo = true, hasAudio = false,
                    isVariableFrameRate = false, estimatedFrameRate = null, exactFrameRate = null,
                    timecodeStart = null, creationTime = null
                )
            )
            val imported = analyzer.analyze(initialAsset, Uri.fromFile(fixture))
            assertEquals(MediaAssetType.VIDEO, imported.assetType)
            assertEquals(width, imported.metadata.width)
            assertEquals(height, imported.metadata.height)
            assertTrue("Analyzer did not identify the generated video stream", imported.metadata.videoStreams.isNotEmpty())
            val sourceStream = imported.metadata.videoStreams.firstOrNull { it.sourceVideoOrdinal == 0 }
                ?: imported.metadata.videoStreams.first()
            assertEquals("Fixture must remain 8-bit", 8, sourceStream.bitDepth)
            assertTrue(
                "Fixture must be independently tagged exact limited-range Rec.709; observed=${sourceStream}",
                sourceStream.exactCicp709 || (sourceStream.nativeColorPrimariesCicp == 1 &&
                    sourceStream.nativeColorTransferCicp == 1 && sourceStream.nativeColorMatrixCicp == 1 &&
                    sourceStream.nativeColorRange == 1)
            )

            val baseClip = TimelineClip(
                id = "fixture-clip", trackId = "video", mediaId = imported.assetId, name = fixture.name,
                sourceIn = 0L, sourceOut = fps.toLong(), timelineStart = 0L, type = ClipType.MEDIA
            )
            val ungradedProject = project(imported, baseClip)
            val gradedClip = baseClip.copy(
                colorGrade = ColorGradeStack(
                    targetType = ColorGradeTarget.CLIP,
                    targetId = baseClip.id,
                    primaryCorrections = ColorGradeParams(saturation = 0f)
                )
            )
            val gradedProject = project(imported, gradedClip)
            val settings = SocialExportPresets.youtube1080p(ungradedProject.id, "android_integration")
                .copy(
                    resolutionWidth = width,
                    resolutionHeight = height,
                    frameRate = com.example.timeline.export.model.ExportFrameRate.FPS_30,
                    bitDepth = 8,
                    includeAudio = includeAudio,
                    codec = exportCodec
                )

            val plain = render(backend, settings, ungradedProject, ungradedOutput)
            val graded = render(backend, settings.copy(exportId = UUID.randomUUID().toString()), gradedProject, gradedOutput)
            val plainFrame = decodedCenterPixel(ungradedOutput)
            val gradedFrame = decodedCenterPixel(gradedOutput)
            val delta = maxOf(
                kotlin.math.abs(plainFrame[0] - gradedFrame[0]),
                kotlin.math.abs(plainFrame[1] - gradedFrame[1]),
                kotlin.math.abs(plainFrame[2] - gradedFrame[2])
            )
            // AVC 4:2:0 + lossy re-encode can shift individual channels; a 24-code-value
            // max-channel separation is deliberately above that noise for this saturated patch.
            assertTrue("Creative grade did not visibly change decoded center patch: plain=${plainFrame.contentToString()} graded=${gradedFrame.contentToString()}", delta >= 24)
            assertOutputReadable(ungradedOutput, width, height, expectedSamplesAtLeast = 20, expectedMime = sourceMime, expectedAudio = includeAudio)
            assertOutputReadable(gradedOutput, width, height, expectedSamplesAtLeast = 20, expectedMime = sourceMime, expectedAudio = includeAudio)

            // Cancel the actual backend coroutine after its encoding stage begins. Only its unique
            // app-owned staging path may be removed; a neighboring pre-existing sentinel is user data.
            val cancellationOutput = File(outputDirectory, "integration-${UUID.randomUUID()}-cancel.mp4")
            val userSentinel = File(outputDirectory, "preserve-${UUID.randomUUID()}.keep")
            val sentinelBytes = "existing user/project data".toByteArray()
            userSentinel.writeBytes(sentinelBytes)
            try {
                val cancelSettings = settings.copy(exportId = UUID.randomUUID().toString())
                assertTrue(backend.validate(cancelSettings, ungradedProject).isValid)
                val cancelJob = ExportJob(UUID.randomUUID().toString(), ungradedProject.id, cancelSettings,
                    outputUri = cancellationOutput.absolutePath)
                assertTrue(backend.prepare(cancelJob))
                val renderWasCancelled = coroutineScope {
                    lateinit var renderTask: kotlinx.coroutines.Job
                    renderTask = launch(start = CoroutineStart.LAZY) {
                        backend.render(cancelJob) { progress ->
                            if (progress.currentStage == "Encoding MP4") renderTask.cancel()
                        }
                    }
                    renderTask.start()
                    renderTask.join()
                    renderTask.isCancelled
                }
                assertTrue("Backend render coroutine should be cancelled after Media3 encoding starts", renderWasCancelled)
                assertFalse("Cancelled backend render left app-owned staging output", cancellationOutput.exists())
                assertTrue("Existing user/project file was removed by cancellation cleanup", userSentinel.isFile)
                assertTrue("Existing user/project file was modified by cancellation cleanup", sentinelBytes.contentEquals(userSentinel.readBytes()))
            } finally {
                userSentinel.delete()
            }

            // Failure/cleanup case: the validated source becomes inaccessible only after prepare.
            // render must fail and remove only its unique app-owned staging output.
            val failingOutput = File(outputDirectory, "integration-${UUID.randomUUID()}-failure.mp4")
            val failingSettings = settings.copy(exportId = UUID.randomUUID().toString())
            assertTrue(backend.validate(failingSettings, ungradedProject).isValid)
            val failingJob = ExportJob(UUID.randomUUID().toString(), ungradedProject.id, failingSettings,
                outputUri = failingOutput.absolutePath)
            assertTrue(backend.prepare(failingJob))
            assertTrue("Could not make the test-owned source inaccessible", fixture.delete())
            backend.render(failingJob) { }
            assertFalse("Failed render left its app-owned staging output behind", failingOutput.exists())
        } finally {
            backend.release()
            // These are unique test-owned staging paths. Never remove any source or other file.
            ungradedOutput.delete()
            gradedOutput.delete()
            fixture.delete()
        }
    }

    private suspend fun render(
        backend: Media3TransformerBackend,
        settings: ExportSettings,
        project: TimelineProject,
        output: File
    ): ExportJob {
        assertFalse("Unique staging output unexpectedly exists", output.exists())
        val validation = backend.validate(settings, project)
        val unsupportedHevcEncoder = settings.codec == com.example.timeline.export.model.ExportCodec.H265 &&
            validation.unsupportedFeatures.any { it.contains("No Android H.265 (HEVC) encoder") }
        assumeTrue(
            "SKIP: device lacks a matching HEVC output encoder for requested 320x240@30 profile: ${validation.unsupportedFeatures}",
            !unsupportedHevcEncoder
        )
        assertTrue("Export validation failed: ${validation.unsupportedFeatures} ${validation.warnings}", validation.isValid)
        val job = ExportJob(UUID.randomUUID().toString(), project.id, settings, outputUri = output.absolutePath)
        assertTrue("Backend could not prepare actual Media3 export", backend.prepare(job))
        backend.render(job) { }
        assertTrue("Media3 render/verifier did not leave a readable staging file", output.isFile && output.length() > 0)
        return job
    }

    private fun project(asset: MediaAsset, clip: TimelineClip) = TimelineProject(
        id = asset.projectId,
        settings = ProjectSettings(asset.projectId, "Android export integration", frameRate = ProjectFrameRatePreset.FPS_30),
        tracks = listOf(TimelineTrack("video", "Video", TrackType.VIDEO, clips = listOf(clip))),
        mediaAssets = listOf(asset)
    )

    /** Encode a short AAC sine fixture, then remux it with the test-owned video without re-encoding. */
    private fun attachAacAudioTrack(videoFile: File, durationUs: Long) {
        val audioOnly = File(context.cacheDir, "audio-${UUID.randomUUID()}.mp4")
        val merged = File(context.cacheDir, "av-${UUID.randomUUID()}.mp4")
        val sampleRate = 48_000
        val channelCount = 2
        val totalFrames = (durationUs * sampleRate / 1_000_000L).toInt()
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var audioMuxer: MediaMuxer? = null
        var audioMuxerStarted = false
        var audioTrack = -1
        var inputDone = false
        var outputDone = false
        var nextFrame = 0
        val info = MediaCodec.BufferInfo()
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            audioMuxer = MediaMuxer(audioOnly.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val deadline = System.nanoTime() + 15_000_000_000L
            while (!outputDone && System.nanoTime() < deadline) {
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val input = requireNotNull(codec.getInputBuffer(inputIndex)).apply { clear() }
                        val remaining = totalFrames - nextFrame
                        if (remaining <= 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, durationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val frames = minOf(1024, remaining)
                            val pcm = input.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            for (frame in 0 until frames) {
                                val value = (kotlin.math.sin(2.0 * Math.PI * 440.0 * (nextFrame + frame) / sampleRate) * 5000.0).toInt().toShort()
                                pcm.put(value); pcm.put(value)
                            }
                            val pts = nextFrame.toLong() * 1_000_000L / sampleRate
                            codec.queueInputBuffer(inputIndex, 0, frames * channelCount * 2, pts, 0)
                            nextFrame += frames
                        }
                    }
                }
                when (val outputIndex = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        audioTrack = requireNotNull(audioMuxer).addTrack(codec.outputFormat)
                        audioMuxer.start(); audioMuxerStarted = true
                    }
                    else -> if (outputIndex >= 0) {
                        val buffer = requireNotNull(codec.getOutputBuffer(outputIndex))
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            check(audioMuxerStarted) { "AAC sample arrived before output format" }
                            buffer.position(info.offset); buffer.limit(info.offset + info.size)
                            requireNotNull(audioMuxer).writeSampleData(audioTrack, buffer, info)
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            check(outputDone && audioMuxerStarted) { "Timed out producing AAC fixture" }
            requireNotNull(audioMuxer).stop(); audioMuxer.release(); audioMuxer = null
        } finally {
            runCatching { codec.stop() }; codec.release()
            if (audioMuxer != null) { runCatching { if (audioMuxerStarted) audioMuxer.stop() }; audioMuxer.release() }
        }
        val videoExtractor = MediaExtractor(); val audioExtractor = MediaExtractor()
        var outputMuxer: MediaMuxer? = null
        var outputStarted = false
        try {
            videoExtractor.setDataSource(videoFile.absolutePath); audioExtractor.setDataSource(audioOnly.absolutePath)
            val videoIndex = (0 until videoExtractor.trackCount).first { videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            val audioIndex = (0 until audioExtractor.trackCount).first { audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            val activeOutputMuxer = MediaMuxer(merged.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            outputMuxer = activeOutputMuxer
            val muxerVideoTrack = activeOutputMuxer.addTrack(videoExtractor.getTrackFormat(videoIndex))
            val muxerAudioTrack = activeOutputMuxer.addTrack(audioExtractor.getTrackFormat(audioIndex))
            activeOutputMuxer.start(); outputStarted = true
            fun writeTrack(extractor: MediaExtractor, sourceTrack: Int, targetTrack: Int) {
                extractor.selectTrack(sourceTrack)
                val sample = ByteBuffer.allocate(512 * 1024)
                val sampleInfo = MediaCodec.BufferInfo()
                while (true) {
                    sample.clear()
                    val size = extractor.readSampleData(sample, 0)
                    if (size < 0) break
                    sampleInfo.set(0, size, extractor.sampleTime, extractor.sampleFlags)
                    activeOutputMuxer.writeSampleData(targetTrack, sample, sampleInfo)
                    extractor.advance()
                }
            }
            writeTrack(videoExtractor, videoIndex, muxerVideoTrack)
            writeTrack(audioExtractor, audioIndex, muxerAudioTrack)
            activeOutputMuxer.stop(); activeOutputMuxer.release(); outputMuxer = null
            check(videoFile.delete() && merged.renameTo(videoFile)) { "Could not replace test-owned video fixture with its A/V mux" }
        } finally {
            videoExtractor.release(); audioExtractor.release()
            if (outputMuxer != null) { runCatching { if (outputStarted) outputMuxer.stop() }; outputMuxer.release() }
            audioOnly.delete(); merged.delete()
        }
    }

    private fun assertOutputReadable(file: File, width: Int, height: Int, expectedSamplesAtLeast: Int, expectedMime: String, expectedAudio: Boolean) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val videoIndex = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == expectedMime }
            val format = extractor.getTrackFormat(videoIndex)
            assertEquals(width, format.getInteger(MediaFormat.KEY_WIDTH))
            assertEquals(height, format.getInteger(MediaFormat.KEY_HEIGHT))
            val duration = format.getLong(MediaFormat.KEY_DURATION)
            assertTrue("Invalid output duration=$duration", duration in 800_000L..1_500_000L)
            extractor.selectTrack(videoIndex)
            val pts = mutableListOf<Long>()
            while (true) {
                val size = extractor.readSampleData(ByteBuffer.allocate(64 * 1024), 0)
                if (size < 0) break
                pts += extractor.sampleTime
                extractor.advance()
            }
            assertTrue("Insufficient encoded samples=${pts.size}", pts.size >= expectedSamplesAtLeast)
            assertTrue("First sample PTS is negative: ${pts.first()}", pts.first() >= 0L)
            assertTrue("Last sample PTS is not within duration: ${pts.last()} / $duration", pts.last() < duration)
            assertTrue("Timestamp sequence is not increasing: $pts", pts.zipWithNext().all { it.second > it.first })
            val audioTracks = (0 until extractor.trackCount).filter { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            assertEquals("Unexpected audio-track count", if (expectedAudio) 1 else 0, audioTracks.size)
            if (expectedAudio) {
                val audioIndex = audioTracks.single()
                val audioFormat = extractor.getTrackFormat(audioIndex)
                val audioDuration = audioFormat.getLong(MediaFormat.KEY_DURATION)
                assertTrue("Audio/video duration diverged: audio=$audioDuration video=$duration", kotlin.math.abs(audioDuration - duration) <= 120_000L)
                extractor.selectTrack(audioIndex)
                val audioPts = mutableListOf<Long>()
                while (true) {
                    val size = extractor.readSampleData(ByteBuffer.allocate(64 * 1024), 0)
                    if (size < 0) break
                    audioPts += extractor.sampleTime
                    extractor.advance()
                }
                assertTrue("Output audio has no readable samples", audioPts.isNotEmpty())
                assertTrue("Audio starts too far from video timeline: ${audioPts.first()}", audioPts.first() in 0L..50_000L)
                assertTrue("Audio sample timestamps are not increasing", audioPts.zipWithNext().all { it.second > it.first })
                assertTrue("Audio ends outside video duration: ${audioPts.last()} / $duration", audioPts.last() <= duration + 120_000L)
            }
        } finally { extractor.release() }
    }

    private fun decodedCenterPixel(file: File): IntArray {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val bitmap = requireNotNull(retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST))
            val pixel = bitmap.getPixel(bitmap.width / 4, bitmap.height / 4)
            return intArrayOf(android.graphics.Color.red(pixel), android.graphics.Color.green(pixel), android.graphics.Color.blue(pixel))
        } finally { retriever.release() }
    }

    /** Create a small tagged 8-bit AVC fixture with solid color quadrants; all output is test-owned. */
    private fun encodeTaggedFixture(file: File, width: Int, height: Int, fps: Int, mime: String) {
        val codecInfo = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            info.isEncoder && runCatching {
                val caps = info.getCapabilitiesForType(mime)
                caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                    caps.videoCapabilities?.areSizeAndRateSupported(width, height, fps.toDouble()) == true
            }.getOrDefault(false)
        }
        assumeTrue("No $mime surface encoder supports fixture dimensions", codecInfo != null)
        file.delete()
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 900_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
        val codec = MediaCodec.createByCodecName(requireNotNull(codecInfo).name)
        var surface: Surface? = null
        var muxer: MediaMuxer? = null
        var track = -1
        var muxerStarted = false
        var eos = false
        val info = MediaCodec.BufferInfo()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val egl = FixtureEgl(surface, width, height)
            try {
                for (frame in 0 until fps) {
                    egl.drawPatches()
                    EGLExt.eglPresentationTimeANDROID(egl.display, egl.surface, frame * 1_000_000_000L / fps)
                    check(EGL14.eglSwapBuffers(egl.display, egl.surface))
                    drain(codec, muxer, info, { track = it }, { muxerStarted = true }, { muxerStarted }, { eos = true })
                }
                codec.signalEndOfInputStream()
                val deadline = System.nanoTime() + 8_000_000_000L
                while (!eos && System.nanoTime() < deadline) {
                    drain(codec, muxer, info, { track = it }, { muxerStarted = true }, { muxerStarted }, { eos = true })
                }
                check(eos) { "Timed out finishing generated AVC fixture" }
            } finally { egl.close() }
            check(muxerStarted) { "Fixture encoder never produced output format" }
            muxer.stop()
        } finally {
            surface?.release()
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.stop() }
            muxer?.release()
        }
    }

    private fun drain(
        codec: MediaCodec, muxer: MediaMuxer, info: MediaCodec.BufferInfo,
        setTrack: (Int) -> Unit, startMuxer: () -> Unit, isMuxerStarted: () -> Boolean, setEos: () -> Unit
    ) {
        while (true) {
            when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    setTrack(muxer.addTrack(codec.outputFormat))
                    muxer.start(); startMuxer()
                }
                else -> if (index >= 0) {
                    val buffer = requireNotNull(codec.getOutputBuffer(index))
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && isMuxerStarted()) {
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(0, buffer, info)
                    }
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(index, false)
                    if (eos) { setEos(); return }
                }
            }
        }
    }

    private class FixtureEgl(input: Surface, private val width: Int, private val height: Int) {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private val config: android.opengl.EGLConfig
        private val context: android.opengl.EGLContext
        val surface: android.opengl.EGLSurface
        init {
            val versions = IntArray(2)
            check(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, versions, 0, versions, 1))
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1); val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RENDERABLE_TYPE, 4, EGL14.EGL_NONE), 0, configs, 0, 1, count, 0) && count[0] > 0)
            config = requireNotNull(configs[0])
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT)
            surface = EGL14.eglCreateWindowSurface(display, config, input, intArrayOf(EGL14.EGL_NONE), 0)
            check(surface != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, surface, surface, context))
            GLES20.glViewport(0, 0, width, height)
        }
        fun drawPatches() {
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
            val colors = arrayOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0.5f, 0.5f, 0.5f))
            for (index in colors.indices) {
                GLES20.glScissor((index % 2) * width / 2, (index / 2) * height / 2, width / 2, height / 2)
                GLES20.glClearColor(colors[index][0], colors[index][1], colors[index][2], 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            }
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        }
        fun close() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context); EGL14.eglTerminate(display)
        }
    }
}
