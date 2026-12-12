package com.example.timeline.export.backend

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.diagnostics.CrashDiagnostics
import com.example.model.colorgrade.ColorMatchParams
import com.example.timeline.core.ClipType
import com.example.timeline.core.ProjectColorSpace
import com.example.timeline.core.Rational
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineFrameMath
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineTrack
import com.example.timeline.core.TrackType
import com.example.timeline.core.StillImageDurationPolicy
import com.example.timeline.core.renderDurationEndFrame
import com.example.timeline.core.mainLayerTrack
import com.example.timeline.core.transform.BlendMode
import com.example.timeline.core.transform.ClipTransform
import com.example.timeline.core.transform.CropParams
import com.example.timeline.core.transform.MotionBlurParams
import com.example.timeline.engine.GradeEvaluationEngine
import com.example.timeline.export.model.ExportBackendType
import com.example.timeline.export.model.ExportCodec
import com.example.timeline.export.model.ExportContainer
import com.example.timeline.export.model.ExportJob
import com.example.timeline.export.model.ExportJobStatus
import com.example.timeline.export.model.ExportProgress
import com.example.timeline.export.model.ExportSettings
import com.example.timeline.export.model.ExportValidationResult
import com.example.timeline.media.FrameRate
import com.example.timeline.media.Media3TransformerLooper
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MotionCamRawFormat
import com.example.timeline.media.DeviceColorCapabilities
import com.example.timeline.media.DeviceColorCapabilityProbe
import com.example.timeline.media.NativeColorEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * A deliberately bounded real export backend.
 *
 * Media3 owns Android demux/decode/encode/mux orchestration. This adapter accepts visible video
 * tracks containing CFR clips whose edits can be represented exactly by trims and a presentation
 * resize. Each track is encoded as a synchronized Media3 sequence; visible sequences are composited
 * in track order, and empty regions on upper tracks remain transparent. Unsupported edits are
 * rejected before export; they are never handed to a placeholder exporter.
 */
internal fun isWithinMedia3ResolutionLimit(
    width: Int,
    height: Int,
    maximumLongEdge: Int,
    maximumShortEdge: Int
): Boolean {
    if (width <= 0 || height <= 0) return false
    return maxOf(width, height) <= maximumLongEdge && minOf(width, height) <= maximumShortEdge
}

internal fun shouldIncludeEmbeddedAudio(
    settings: ExportSettings,
    trackMuted: Boolean,
    clipHasAudio: List<Boolean>
): Boolean = settings.includeAudio && !trackMuted && clipHasAudio.isNotEmpty() && clipHasAudio.all { it }

internal fun shouldRemoveClipAudio(
    includeAudio: Boolean,
    clipTrackIndex: Int,
    audioTrackIndex: Int?,
    isImage: Boolean
): Boolean = !includeAudio || audioTrackIndex == null || clipTrackIndex != audioTrackIndex || isImage

/** Map source presentation timestamps through the clip trim and timeline in-point. */
internal fun sourcePresentationTimeToTimelineFrame(
    presentationTimeUs: Long,
    sourceInFrame: Long,
    timelineStartFrame: Long,
    frameRate: Rational
): Long? {
    if (presentationTimeUs < 0L || sourceInFrame < 0L || timelineStartFrame < 0L) return null
    val sourceFrame = TimelineFrameMath.framesFromMicroseconds(presentationTimeUs, frameRate) ?: return null
    if (sourceFrame < sourceInFrame) return null
    return runCatching {
        Math.addExact(timelineStartFrame, Math.subtractExact(sourceFrame, sourceInFrame))
    }.getOrNull()
}

/** Two track timelines can share one decoder/compositor input only when their active intervals do not overlap. */
internal fun trackIntervalsCanShareRenderInput(
    firstTrack: List<Pair<Long, Long>>,
    secondTrack: List<Pair<Long, Long>>
): Boolean {
    if ((firstTrack + secondTrack).any { (start, end) -> start < 0L || end <= start }) return false
    return firstTrack.none { (firstStart, firstEnd) ->
        secondTrack.any { (secondStart, secondEnd) -> firstStart < secondEnd && secondStart < firstEnd }
    }
}

internal fun isMedia3CompositorTransformSupported(
    transform: ClipTransform,
    frameWidth: Int = 1920,
    frameHeight: Int = 1080
): Boolean {
    if (!transform.scaleX.isFinite() || !transform.scaleY.isFinite() ||
        transform.scaleX <= 0f || transform.scaleY <= 0f ||
        !transform.opacity.isFinite() || transform.opacity !in 0f..1f ||
        frameWidth <= 0 || frameHeight <= 0
    ) return false
    val params = transform.transformParams
    return !transform.hasKeyframes() &&
        params.positionX.isFinite() && params.positionY.isFinite() &&
        kotlin.math.abs(params.positionX) <= frameWidth / 2f &&
        kotlin.math.abs(params.positionY) <= frameHeight / 2f &&
        params.rotationDegrees.isFinite() &&
        params.anchorX.isFinite() && params.anchorX in 0f..1f &&
        params.anchorY.isFinite() && params.anchorY in 0f..1f &&
        transform.cropParams == CropParams() &&
        !transform.perspectiveParams.enabled &&
        transform.motionBlurParams == MotionBlurParams() &&
        transform.blendMode == BlendMode.NORMAL
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun hdrModeForExport(hasHdrInput: Boolean): Int = if (hasHdrInput) {
    Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
} else {
    Composition.HDR_MODE_KEEP_HDR
}

internal interface Media3CodecSupportProbe {
    fun hasVideoEncoder(settings: ExportSettings, requireHardware: Boolean): Boolean
    fun hasAudioEncoder(sampleRate: Int, channelCount: Int, bitrate: Int): Boolean
    fun hasMcrawIntermediateEncoder(width: Int, height: Int, frameRate: Float, bitrate: Int): Boolean = false
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Media3TransformerBackend internal constructor(
    context: Context,
    private val codecSupportProbe: Media3CodecSupportProbe = AndroidMedia3CodecSupportProbe,
    colorCapabilityProbe: DeviceColorCapabilityProbe? = null,
    private val diagnosticsStage: (String) -> Unit = {}
) : ExportBackend {
    override val backendType: ExportBackendType = ExportBackendType.MEDIA3_TRANSFORMER

    private val appContext = context.applicationContext
    private val resolvedColorCapabilityProbe = colorCapabilityProbe ?: DeviceColorCapabilities(diagnosticsStage)
    private val colorCapabilitySnapshot: com.example.timeline.media.DeviceColorCapabilitySnapshot? by lazy(LazyThreadSafetyMode.NONE) {
        diagnosticsStage("capabilities: query display, GLES context and Android codecs")
        runCatching { resolvedColorCapabilityProbe.probe(appContext) }.getOrNull()
    }
    private val verifiedOutputPolicy = VerifiedExportOutputPolicy(
        File(
            appContext.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)
                ?: File(appContext.filesDir, android.os.Environment.DIRECTORY_MOVIES),
            ".cinema_cut_pro_staging"
        )
    )
    private val activeExports = ConcurrentHashMap<String, ActiveExport>()
    private val activeMcrawCancellation = ConcurrentHashMap<String, AtomicBoolean>()
    @Volatile private var projectRef: TimelineProject? = null

    private data class ActiveClip(
        val clip: TimelineClip,
        val track: TimelineTrack,
        val asset: MediaAsset
    )

    private data class ExportClipPlan(
        val clipId: String,
        val timelineStartFrame: Long,
        val timelineDurationFrames: Long,
        val sourceUri: Uri,
        val sourceStartFrame: Long,
        val sourceEndFrameExclusive: Long,
        val startPositionUs: Long,
        val endPositionUs: Long,
        val adjustmentParams: VideoAdjustmentParams?,
        val sourceClip: TimelineClip,
        val projectTrackIndex: Int,
        val asset: MediaAsset,
        val transform: ClipTransform,
        val isImage: Boolean
    )

    private data class McrawIntermediateClip(
        val sourceUri: Uri,
        val startPositionUs: Long,
        val endPositionUs: Long
    )

    private data class ExportVideoTrackPlan(
        val trackId: String,
        val clips: List<ExportClipPlan>
    )

    private data class ExportPlan(
        val tracks: List<ExportVideoTrackPlan>,
        val outputFrameCount: Long,
        val includeAudio: Boolean,
        val hasHdrInput: Boolean,
        val sourceColorEvidence: List<SourceColorEvidence>,
        val outputColorPlan: ExportColorPlan,
    )

    private data class ActiveExport(
        val transformer: Transformer,
        val listener: Transformer.Listener,
        val looper: Media3TransformerLooper
    )

    override fun getCapabilities(): ExportBackendCapability {
        val deviceColor = colorCapabilitySnapshot
        return ExportBackendCapability(
        backendAvailable = true,
        // Media3 delegates codec choice to the Android device; hardware acceleration is not
        // guaranteed on every supported device, so do not advertise it as a promise.
        hardwareAccelerated = false,
        supportedCodecs = listOf(ExportCodec.H264),
        supportedContainers = listOf(ExportContainer.MP4),
        maxResolutionWidth = 3840,
        maxResolutionHeight = 2160,
        maxFps = 120f,
        supportsHDR = deviceColor?.let { hasProvableHdrSupport(Build.VERSION.SDK_INT, it.hevcMain10, it.abgr2101010, it.hdrEditing) } ?: false,
        supportsAlpha = false,
        supportsAudioMix = false,
        // Multiple synchronized visible video sequences are composed; upper layers can overlay base video.
        supportsVideoComposition = true,
        supportsProRes = false,
        supportsAV1 = false,
        supports10Bit = deviceColor?.let { hasProvableMain10SurfaceSupport(Build.VERSION.SDK_INT, it.hevcMain10, it.abgr2101010, it.yuvP010, it.surfaceInput) } ?: false,
        supportsBatch = true,
        supportsCancel = true
        )
    }

    override fun validate(settings: ExportSettings, project: TimelineProject): ExportValidationResult {
        projectRef = project
        diagnosticsStage("backend validation: inspect project and export settings")
        val errors = collectValidationErrors(settings, project)
        return ExportValidationResult(
            isValid = errors.isEmpty(),
            unsupportedFeatures = errors,
            warnings = collectValidationWarnings(settings, project),
            errorMessage = errors.firstOrNull()
        )
    }

    override suspend fun prepare(job: ExportJob): Boolean {
        val project = projectRef ?: return false
        if (job.projectId != project.id || !validate(job.settings, project).isValid) return false
        val outputPath = job.outputUri ?: return false
        val output = File(outputPath)
        if (output.isDirectory) return false
        val parent = output.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        if (!parent.isDirectory || !parent.canWrite()) return false

        // Never delete/replace a pre-existing path during prepare. The supplied path must be the
        // app-owned temporary export file; user-visible publication occurs only after verification.
        if (!verifiedOutputPolicy.destinationIsAvailable(output)) return false
        return prepareLutData(project)
    }

    /**
     * The shared preview/export shader samples LUT textures from the repository cache. Load
     * every LUT referenced by the composed export params so exported pixels match preview
     * instead of silently dropping an uncached LUT; a missing LUT file fails the export.
     */
    private suspend fun prepareLutData(project: TimelineProject): Boolean {
        com.example.model.colorgrade.lut.LutRepository.initialize(appContext)
        val lutIds = project.tracks.asSequence()
            .filter { it.type == TrackType.VIDEO && it.isVisible }
            .flatMap { track ->
                val trackIndex = project.tracks.indexOfFirst { it.id == track.id }
                track.clips.asSequence().filter { it.isEnabled }
                    .map { clip -> effectiveAdjustmentParams(project, trackIndex, clip).lutId }
            }
            .filterNotNull()
            .distinct()
            .toList()
        for (lutId in lutIds) {
            if (com.example.model.colorgrade.lut.LutRepository.getCachedData(lutId) == null &&
                com.example.model.colorgrade.lut.LutRepository.loadLutData(lutId) == null
            ) {
                return false
            }
        }
        return true
    }

    override suspend fun render(job: ExportJob, onProgress: (ExportProgress) -> Unit) {
        val startedAtMs = System.currentTimeMillis()
        var activeExport: ActiveExport? = null
        var transformerLooper: Media3TransformerLooper? = null
        var succeeded = false
        var outputFile: File? = null
        var mcrawTempDirectory: File? = null
        var gapTempDirectory: File? = null
        var totalFrames = 0L
        var failureStage = "export setup"
        val codecEventLog = BoundedCodecEventLog()

        try {
            val project = projectRef ?: error("The project must be validated before export.")
            require(job.projectId == project.id) { "Export job project does not match the validated project." }
            val cancellationFlag = AtomicBoolean(false)
            activeMcrawCancellation[job.jobId] = cancellationFlag
            val renderJob = currentCoroutineContext()[Job]
            val isCancelled = { cancellationFlag.get() || renderJob?.isActive == false }
            failureStage = "export plan validation"
            val plan = createPlanOrThrow(job.settings, project)
            plan.sourceColorEvidence.forEach { evidence ->
                codecEventLog.add("source color evidence source=${evidence.evidenceSource} androidStandard=${evidence.androidColorStandard ?: "absent"} androidTransfer=${evidence.androidColorTransfer ?: "absent"} androidRange=${evidence.androidColorRange ?: "absent"} nativeProbedBitDepth=${evidence.probedBitDepth ?: "unknown"}")
            }
            totalFrames = plan.outputFrameCount
            val targetOutputFile = File(job.outputUri ?: error("No output file was provided."))
            require(targetOutputFile.parentFile?.isDirectory == true) { "The export output directory is unavailable." }
            check(verifiedOutputPolicy.destinationIsAvailable(targetOutputFile)) {
                "The app-owned export staging file already exists or is outside the staging directory; it was left untouched."
            }
            // This path is the app-owned temporary output created by ExportScreen, not the user's
            // selected destination. BatchExportManager publishes it only after COMPLETED status.
            outputFile = targetOutputFile

            val mcrawSources = plan.tracks.flatMap { it.clips }.filter { MotionCamRawFormat.isMcrawAsset(it.asset) }
            val mcrawIntermediates = mutableMapOf<String, McrawIntermediateClip>()
            val mcrawProgressWeight = if (mcrawSources.isEmpty()) 0 else MCRAW_PREPARE_PROGRESS_PERCENT
            if (mcrawSources.isNotEmpty()) {
                mcrawTempDirectory = File(appContext.cacheDir, "mcraw-export-${UUID.randomUUID()}")
                require(mcrawTempDirectory?.mkdirs() == true) { "Could not create the temporary MotionCam export directory." }
                mcrawSources.forEachIndexed { sourceIndex, sourcePlan ->
                    if (isCancelled()) throw CancellationException("MotionCam RAW export was cancelled.")
                    val intermediateFile = File(mcrawTempDirectory!!, "clip-${sourceIndex + 1}.mp4")
                    val preparationStartPercent =
                        (sourceIndex.toDouble() / mcrawSources.size.toDouble() * mcrawProgressWeight)
                            .roundToLong().toInt().coerceIn(0, mcrawProgressWeight)
                    var lastPreparationPercent = preparationStartPercent
                    onProgress(
                        progress(
                            jobId = job.jobId,
                            status = ExportJobStatus.ENCODING,
                            percent = preparationStartPercent,
                            totalFrames = totalFrames,
                            startedAtMs = startedAtMs,
                            stage = "Developing MotionCam RAW"
                        )
                    )
                    failureStage = "MotionCam RAW intermediate encode"
                    val conversionResult = withContext(Dispatchers.IO) {
                        McrawVideoTranscoder(appContext).transcode(
                            sourceUri = sourcePlan.sourceUri,
                            outputFile = intermediateFile,
                            maximumEdge = min(
                                McrawVideoTranscoder.MAX_RENDER_EDGE,
                                maxOf(job.settings.resolutionWidth, job.settings.resolutionHeight)
                            ),
                            sourceStartFrame = sourcePlan.sourceStartFrame,
                            sourceEndFrameExclusive = sourcePlan.sourceEndFrameExclusive,
                            sourceStartUs = sourcePlan.startPositionUs,
                            sourceEndUs = sourcePlan.endPositionUs,
                            frameRate = Rational(job.settings.frameRate.numerator, job.settings.frameRate.denominator),
                            bitrate = job.settings.videoBitrate,
                            isCancelled = isCancelled
                        ) { completedFrames, sourceFrameCount ->
                            val sourceFraction = if (sourceFrameCount > 0) {
                                completedFrames.toDouble() / sourceFrameCount.toDouble()
                            } else {
                                0.0
                            }
                            val totalFraction = (sourceIndex + sourceFraction) / mcrawSources.size.toDouble()
                            val percent = (totalFraction * mcrawProgressWeight).roundToLong().toInt()
                                .coerceIn(0, mcrawProgressWeight)
                            if (percent != lastPreparationPercent) {
                                lastPreparationPercent = percent
                                onProgress(
                                    progress(
                                        jobId = job.jobId,
                                        status = ExportJobStatus.ENCODING,
                                        percent = percent,
                                        totalFrames = totalFrames,
                                        startedAtMs = startedAtMs,
                                        stage = "Developing MotionCam RAW"
                                    )
                                )
                            }
                        }
                    }
                    if (isCancelled()) throw CancellationException("MotionCam RAW export was cancelled.")
                    mcrawIntermediates[sourcePlan.clipId] = McrawIntermediateClip(
                        sourceUri = Uri.fromFile(intermediateFile),
                        startPositionUs = conversionResult.trimStartUs,
                        endPositionUs = conversionResult.trimEndUs
                    )
                }
            }

            val completion = CompletableDeferred<Throwable?>()
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    completion.complete(null)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    completion.complete(exportException)
                }
            }

            val projectFps = project.settings.getFpsRational()
            val timelineEndFrame = plan.tracks.flatMap { it.clips }.maxOfOrNull { clip ->
                Math.addExact(clip.timelineStartFrame, clip.timelineDurationFrames)
            } ?: 0L
            val hasTimelineGaps = plan.tracks.any { trackPlan ->
                var end = 0L
                var hasGap = false
                trackPlan.clips.forEach { clip ->
                    if (clip.timelineStartFrame > end) hasGap = true
                    end = maxOf(end, Math.addExact(clip.timelineStartFrame, clip.timelineDurationFrames))
                }
                hasGap || end < timelineEndFrame
            }
            val blackGapFile = if (hasTimelineGaps) {
                val directory = File(appContext.cacheDir, "timeline-gap-export-${UUID.randomUUID()}")
                require(directory.mkdirs()) { "Could not create temporary timeline-gap media." }
                gapTempDirectory = directory
                File(directory, "black.png").also { file ->
                    val bitmap = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(android.graphics.Color.BLACK)
                        file.outputStream().use { output ->
                            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) {
                                "Could not prepare black-gap media for export."
                            }
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
            } else null
            // Video rows with disjoint active intervals share one Media3 video input. Keep audio
            // attached only to clips from the base track (below), so this coalescing also applies
            // when that sequence carries audio. Overlapping rows remain separate compositor inputs.
            val compositionTracks = coalesceAdjacentNonOverlappingTracks(
                tracks = plan.tracks
            )
            val audioTrackProjectIndex = plan.tracks.firstOrNull()?.clips?.firstOrNull()?.projectTrackIndex
            val sequences = compositionTracks.mapIndexed { trackIndex, trackPlan ->
                val isAudioTrack = plan.includeAudio && trackPlan.clips.any { it.projectTrackIndex == audioTrackProjectIndex }
                val sequenceBuilder = EditedMediaItemSequence.Builder(
                    if (isAudioTrack) {
                        setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO, androidx.media3.common.C.TRACK_TYPE_VIDEO)
                    } else {
                        setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                    }
                )
                var timelineEnd = 0L
                trackPlan.clips.forEach { clipPlan ->
                    if (isCancelled()) throw CancellationException("Export was cancelled.")
                    if (clipPlan.timelineStartFrame > timelineEnd) {
                        val gapFrames = Math.subtractExact(clipPlan.timelineStartFrame, timelineEnd)
                        val gapDurationUs = TimelineFrameMath.microsecondsFromFrames(gapFrames, projectFps)
                            ?: error("Timeline gap duration exceeds the supported media range.")
                        if (trackIndex == 0) {
                            val gapFile = blackGapFile ?: error("Could not create temporary black-gap media.")
                            val gapItem = MediaItem.Builder()
                                .setUri(Uri.fromFile(gapFile))
                                .setImageDurationMs((gapDurationUs / 1_000L).coerceAtLeast(1L))
                                .build()
                            sequenceBuilder.addItem(
                                EditedMediaItem.Builder(gapItem)
                                    .setDurationUs(gapDurationUs.coerceAtLeast(1L))
                                    .setFrameRate(job.settings.frameRate.floatValue.roundToInt().coerceAtLeast(1))
                                    .setRemoveAudio(true)
                                    .setEffects(
                                        Effects(
                                            emptyList(),
                                            listOf(Presentation.createForWidthAndHeight(
                                                job.settings.resolutionWidth,
                                                job.settings.resolutionHeight,
                                                Presentation.LAYOUT_SCALE_TO_FIT
                                            ))
                                        )
                                    )
                                    .build()
                            )
                        } else {
                            // A Media3 gap emits no overlay frames, allowing lower video layers through.
                            sequenceBuilder.addGap(gapDurationUs.coerceAtLeast(1L))
                        }
                    }
                    val mcrawIntermediate = mcrawIntermediates[clipPlan.clipId]
                    val exportSourceUri = mcrawIntermediate?.sourceUri ?: clipPlan.sourceUri
                    val exportStartUs = mcrawIntermediate?.startPositionUs ?: clipPlan.startPositionUs
                    val exportEndUs = mcrawIntermediate?.endPositionUs ?: clipPlan.endPositionUs
                    val sourceItemBuilder = MediaItem.Builder().setUri(exportSourceUri)
                    if (clipPlan.isImage) {
                        sourceItemBuilder.setImageDurationMs(
                            (Math.subtractExact(exportEndUs, exportStartUs) / 1_000L).coerceAtLeast(1L)
                        )
                    } else {
                        sourceItemBuilder.setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionUs(exportStartUs)
                                .setEndPositionUs(exportEndUs)
                                .build()
                        )
                    }
                    val sourceItem = sourceItemBuilder.build()
                    val videoEffects = buildList<Effect> {
                        if (!clipPlan.isImage) {
                            // Normalize faster CFR sources to the selected project output rate by
                            // dropping frames before composition, instead of rejecting the export.
                            add(FrameDropEffect.createDefaultFrameDropEffect(job.settings.frameRate.floatValue))
                        }
                        val animatedGrade = hasAnimatedGrade(project, clipPlan)
                        val gradeActive = clipPlan.adjustmentParams != null || animatedGrade
                        val colorRequirement = if (clipPlan.isImage) {
                            ExportColorRequirement(
                                ExportColorRequirement.Status.IDENTITY, "image transform handled by Media3",
                                job.settings.colorOutput.name, "image pipeline selection"
                            )
                        } else {
                            ExportColorRequirement.derive(
                                primaryVideoStream(clipPlan.asset.metadata.videoStreams),
                                clipPlan.adjustmentParams,
                                job.settings.colorOutput
                            )
                        }
                        val effectDecision = ExportColorEffectPolicy.select(colorRequirement, gradeActive)
                        check(effectDecision != ExportColorEffectPolicy.Effect.REJECT) {
                            colorRequirement.exportError() ?: "Color effect selection rejected this clip."
                        }
                        if (ExportColorEffectPolicy.requiresRenderEffect(effectDecision)) {
                            val snapshot = clipPlan.adjustmentParams ?: VideoAdjustmentParams.default()
                            val provider: ((Long) -> VideoAdjustmentParams)? = if (!animatedGrade) null else { ptsUs ->
                                val timelineFrame = sourcePresentationTimeToTimelineFrame(
                                    presentationTimeUs = ptsUs,
                                    sourceInFrame = clipPlan.sourceClip.sourceIn,
                                    timelineStartFrame = clipPlan.timelineStartFrame,
                                    frameRate = projectFps
                                )
                                val sourceFrame = TimelineFrameMath.framesFromMicroseconds(ptsUs, projectFps)
                                if (timelineFrame == null || sourceFrame == null) snapshot
                                else GradeEvaluationEngine.evaluateClipWithAdjustmentLayers(
                                    project = project,
                                    clip = clipPlan.sourceClip,
                                    videoTrackIndex = clipPlan.projectTrackIndex,
                                    clipGradeFrame = sourceFrame,
                                    timelineFrame = timelineFrame
                                )
                            }
                            add(createMedia3ClipAdjustmentEffect(snapshot, provider))
                        }
                        add(
                            Presentation.createForWidthAndHeight(
                                job.settings.resolutionWidth,
                                job.settings.resolutionHeight,
                                Presentation.LAYOUT_SCALE_TO_FIT
                            )
                        )
                    }
                    val editedItemBuilder = EditedMediaItem.Builder(sourceItem)
                        .setRemoveAudio(shouldRemoveClipAudio(
                            includeAudio = plan.includeAudio,
                            clipTrackIndex = clipPlan.projectTrackIndex,
                            audioTrackIndex = audioTrackProjectIndex,
                            isImage = clipPlan.isImage
                        ))
                        .setEffects(Effects(emptyList(), videoEffects))
                    if (clipPlan.isImage) {
                        editedItemBuilder
                            .setDurationUs(Math.subtractExact(exportEndUs, exportStartUs).coerceAtLeast(1L))
                            .setFrameRate(job.settings.frameRate.floatValue.roundToInt().coerceAtLeast(1))
                    }
                    sequenceBuilder.addItem(editedItemBuilder.build())
                    timelineEnd = Math.addExact(clipPlan.timelineStartFrame, clipPlan.timelineDurationFrames)
                }
                if (timelineEnd < timelineEndFrame) {
                    val gapFrames = Math.subtractExact(timelineEndFrame, timelineEnd)
                    val gapDurationUs = TimelineFrameMath.microsecondsFromFrames(gapFrames, projectFps)
                        ?: error("Timeline tail duration exceeds the supported media range.")
                    if (trackIndex == 0) {
                        val gapFile = blackGapFile ?: error("Could not create temporary black-gap media.")
                        val gapItem = MediaItem.Builder()
                            .setUri(Uri.fromFile(gapFile))
                            .setImageDurationMs((gapDurationUs / 1_000L).coerceAtLeast(1L))
                            .build()
                        sequenceBuilder.addItem(
                            EditedMediaItem.Builder(gapItem)
                                .setDurationUs(gapDurationUs.coerceAtLeast(1L))
                                .setFrameRate(job.settings.frameRate.floatValue.roundToInt().coerceAtLeast(1))
                                .setRemoveAudio(true)
                                .setEffects(Effects(emptyList(), listOf(
                                    Presentation.createForWidthAndHeight(
                                        job.settings.resolutionWidth,
                                        job.settings.resolutionHeight,
                                        Presentation.LAYOUT_SCALE_TO_FIT
                                    )
                                )))
                                .build()
                        )
                    } else {
                        sequenceBuilder.addGap(gapDurationUs.coerceAtLeast(1L))
                    }
                }
                sequenceBuilder.build()
            }
            // Media3 draws composition input 0 as the foreground. Reverse the base-to-top
            // project track list so the highest video layer is foreground and Main is the base.
            val compositorTrackOrder = compositionTracks.asReversed()
            val compositorSettings = object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: List<Size>): Size =
                    Size(job.settings.resolutionWidth, job.settings.resolutionHeight)

                override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                    val track = compositorTrackOrder.getOrNull(inputId)
                        ?: return StaticOverlaySettings.Builder().build()
                    val projectFrame = TimelineFrameMath.framesFromMicroseconds(presentationTimeUs, projectFps)
                        ?: return StaticOverlaySettings.Builder().build()
                    val activeClip = track.clips.firstOrNull { clip ->
                        val endFrame = runCatching {
                            Math.addExact(clip.timelineStartFrame, clip.timelineDurationFrames)
                        }.getOrNull() ?: return@firstOrNull false
                        projectFrame >= clip.timelineStartFrame && projectFrame < endFrame
                    }
                    val transform = activeClip?.transform ?: ClipTransform.defaultTransform()
                    val params = transform.transformParams
                    // Match the preview's pivot semantics: the selected anchor in the clip is
                    // placed at clip position, then the content is scaled/rotated around it.
                    val anchorOffsetX = (params.anchorX - 0.5f) * job.settings.resolutionWidth
                    val anchorOffsetY = (params.anchorY - 0.5f) * job.settings.resolutionHeight
                    return StaticOverlaySettings.Builder()
                        .setBackgroundFrameAnchor(
                            ((transform.positionX + anchorOffsetX) * 2f / job.settings.resolutionWidth).coerceIn(-1f, 1f),
                            (-(transform.positionY + anchorOffsetY) * 2f / job.settings.resolutionHeight).coerceIn(-1f, 1f)
                        )
                        .setOverlayFrameAnchor(params.anchorX * 2f - 1f, 1f - params.anchorY * 2f)
                        .setScale(
                            transform.scaleX * if (params.flipHorizontal) -1f else 1f,
                            transform.scaleY * if (params.flipVertical) -1f else 1f
                        )
                        // Compose preview angles use screen coordinates (positive clockwise),
                        // whereas Media3's compositor API documents counter-clockwise degrees.
                        .setRotationDegrees(-params.rotationDegrees)
                        .setAlphaScale(transform.opacity)
                        .build()
                }
            }
            val outputProfile = resolveExportVideoProfile(job.settings)
                ?: error("Unsupported codec / bit-depth / color profile combination.")
            val media3SequenceOrder = sequences.asReversed()
            val clipTransforms = compositionTracks.flatMap { it.clips }.map { it.transform }
            if (!Media3CompositionGraphPolicy.canRepresentSingleInputTransforms(media3SequenceOrder, clipTransforms)) {
                error("This edit uses per-clip transform, position, opacity, or keyframe settings that Media3 1.11.1 cannot represent faithfully in its single-input video graph. Add a second overlapping video layer or reset the unsupported transform before exporting.")
            }
            val composition = Media3CompositionGraphPolicy.buildComposition(
                sequences = media3SequenceOrder,
                hdrMode = if (outputProfile == ExportVideoProfile.HEVC_10_HLG_2020 || outputProfile == ExportVideoProfile.HEVC_10_HDR10_PQ_2020) Composition.HDR_MODE_KEEP_HDR else hdrModeForExport(plan.hasHdrInput),
                compositorSettings = compositorSettings
            )

            val videoBitrateMode = when (job.settings.bitrateMode) {
                ExportSettings.BitrateMode.CBR -> android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                ExportSettings.BitrateMode.AUTO,
                ExportSettings.BitrateMode.VBR -> android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                ExportSettings.BitrateMode.CRF -> error("CRF bitrate mode is not supported by this Android encoder adapter.")
            }
            val requestedCodecProfile = when (outputProfile) {
                ExportVideoProfile.AVC_8_SDR_709 -> MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
                ExportVideoProfile.HEVC_8_SDR_709 -> MediaCodecInfo.CodecProfileLevel.HEVCProfileMain
                ExportVideoProfile.HEVC_10_HLG_2020, ExportVideoProfile.HEVC_10_SDR_MAIN10 -> MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                ExportVideoProfile.HEVC_10_HDR10_PQ_2020 -> if (Build.VERSION.SDK_INT >= 29) MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 else error("HDR10 Main10 profile requires Android 10 or newer")
            }
            val strictSdrMain10 = outputProfile == ExportVideoProfile.HEVC_10_SDR_MAIN10
            val main10Choice = if (strictSdrMain10) {
                StrictHevcMain10Selection.selectDefault(job.settings.resolutionWidth, job.settings.resolutionHeight, job.settings.frameRate.floatValue, job.settings.videoBitrate) { codecEventLog.add(it) }
                    ?: error("No selected HEVC encoder/profile-level candidate satisfies ${job.settings.resolutionWidth}x${job.settings.resolutionHeight}@${job.settings.frameRate.floatValue} fps and ${job.settings.videoBitrate} bps. See redacted per-codec capability rejection diagnostics; choose a supported size, frame rate, or bitrate. 10-bit fallback is disabled.")
            } else null
            val requestedCodecLevel = main10Choice?.level ?: VideoEncoderSettings.NO_VALUE
            val videoEncoderSettingsBuilder = VideoEncoderSettings.Builder()
                .setBitrate(job.settings.videoBitrate)
                .setBitrateMode(videoBitrateMode)
                .setiFrameIntervalSeconds(job.settings.keyframeInterval.toFloat())
            if (outputProfile != ExportVideoProfile.AVC_8_SDR_709) {
                videoEncoderSettingsBuilder.setEncodingProfileLevel(requestedCodecProfile, requestedCodecLevel)
            }
            val videoEncoderSettings = videoEncoderSettingsBuilder.build()
            val encoderFactoryBuilder = DefaultEncoderFactory.Builder(appContext)
                .setRequestedVideoEncoderSettings(videoEncoderSettings)
                .setEnableFallback(false)
            if (main10Choice != null) encoderFactoryBuilder.setVideoEncoderSelector(StrictHevcMain10Selection.selector(main10Choice))
            if (plan.includeAudio) {
                encoderFactoryBuilder.setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder().setBitrate(job.settings.audioBitrate).build()
                )
            }
            codecEventLog.add("encoder selection requested mime=${if (outputProfile == ExportVideoProfile.AVC_8_SDR_709) MimeTypes.VIDEO_H264 else MimeTypes.VIDEO_H265} size=${job.settings.resolutionWidth}x${job.settings.resolutionHeight} fps=${job.settings.frameRate.floatValue} bitrate=${job.settings.videoBitrate} requestedProfile=$requestedCodecProfile requestedLevel=$requestedCodecLevel selectedCodec=${main10Choice?.info?.name?.take(100) ?: "Media3 selector"} bitDepth=${job.settings.bitDepth}; requested/advertised settings are not proof of configured encoder or output")
            val encoderFactory = RecordingEncoderFactory(encoderFactoryBuilder.build(), codecEventLog::add)

            onProgress(
                progress(
                    jobId = job.jobId,
                    status = ExportJobStatus.ENCODING,
                    percent = mcrawProgressWeight,
                    totalFrames = totalFrames,
                    startedAtMs = startedAtMs,
                    stage = if (mcrawSources.isEmpty()) "Preparing Android encoder" else "Preparing final MP4 encode"
                )
            )

            failureStage = "Media3 Transformer startup"
            val ownedLooper = Media3TransformerLooper("ExportTransformer-${job.jobId.take(24)}")
            transformerLooper = ownedLooper
            val transformer = ownedLooper.run {
                val builtTransformer = Transformer.Builder(appContext)
                    .setLooper(ownedLooper.looper)
                    .setVideoMimeType(if (outputProfile == ExportVideoProfile.AVC_8_SDR_709) MimeTypes.VIDEO_H264 else MimeTypes.VIDEO_H265)
                    .apply {
                        if (plan.includeAudio) setAudioMimeType(MimeTypes.AUDIO_AAC)
                    }
                    .setEncoderFactory(encoderFactory)
                    .addListener(listener)
                    .build()
                val active = ActiveExport(builtTransformer, listener, ownedLooper)
                activeExports[job.jobId] = active
                activeExport = active
                builtTransformer.start(composition, targetOutputFile.absolutePath)
                builtTransformer
            }

            failureStage = "Media3 decode, effects, encode, or mux"
            val progressHolder = ProgressHolder()
            var lastReportedPercent = -1
            while (!completion.isCompleted) {
                currentCoroutineContext().ensureActive()
                delay(PROGRESS_POLL_INTERVAL_MS)
                val progressState = transformerLooper!!.run { transformer.getProgress(progressHolder) }
                if (progressState == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val transformerPercent = progressHolder.progress.coerceIn(0, 99)
                    val percent = mcrawProgressWeight +
                        ((100 - mcrawProgressWeight) * transformerPercent / 100f).roundToLong().toInt()
                    val boundedPercent = percent.coerceIn(mcrawProgressWeight, 99)
                    if (boundedPercent != lastReportedPercent) {
                        lastReportedPercent = boundedPercent
                        onProgress(
                            progress(
                                jobId = job.jobId,
                                status = ExportJobStatus.ENCODING,
                                percent = boundedPercent,
                                totalFrames = totalFrames,
                                startedAtMs = startedAtMs,
                                stage = "Encoding MP4"
                            )
                        )
                    }
                }
            }

            val exportFailure = completion.await()
            if (exportFailure != null) throw exportFailure
            if (!outputFile.isFile || outputFile.length() <= 0L) {
                error("Media3 completed without producing a non-empty MP4 file.")
            }
            onProgress(progress(job.jobId, ExportJobStatus.ENCODING, 99, totalFrames, startedAtMs, "Finalizing output"))
            val stagingOutput = outputFile ?: error("No app-owned staging output was created.")
            failureStage = "MP4 output verification"
            onProgress(progress(job.jobId, ExportJobStatus.ENCODING, 99, totalFrames, startedAtMs, "Verifying output"))
            verifiedOutputPolicy.verifyBeforeSuccess(stagingOutput) { staging ->
                verifyPlayableMp4(staging, plan.includeAudio, job.settings, outputProfile, plan.outputColorPlan, codecEventLog::add)
            }

            succeeded = true
            onProgress(
                progress(
                    jobId = job.jobId,
                    status = ExportJobStatus.COMPLETED,
                    percent = 100,
                    totalFrames = totalFrames,
                    startedAtMs = startedAtMs,
                    stage = "MP4 export complete"
                )
            )
        } catch (cancelled: CancellationException) {
            verifiedOutputPolicy.cleanupStaging(outputFile)
            throw cancelled
        } catch (failure: Exception) {
            verifiedOutputPolicy.cleanupStaging(outputFile)
            val diagnosticFailure = if (codecEventLog.snapshot().isEmpty()) failure else
                IllegalStateException("Bounded codec lifecycle events:\n${codecEventLog.render()}", failure)
            runCatching {
                CrashDiagnostics.recordFailure(
                    appContext,
                    title = "Video export failed",
                    stage = failureStage,
                    error = diagnosticFailure
                )
            }
            onProgress(
                ExportProgress(
                    jobId = job.jobId,
                    status = ExportJobStatus.FAILED,
                    progressPercent = 0f,
                    renderedFrames = 0L,
                    totalFrames = totalFrames,
                    elapsedMs = System.currentTimeMillis() - startedAtMs,
                    estimatedRemainingMs = 0L,
                    currentStage = "Export failed",
                    errorMessage = buildString {
                        append("Export failed during $failureStage. ")
                        if (job.settings.bitDepth == 10) {
                            append("Requested HEVC Main10 profile; no 10-to-8-bit fallback was attempted. ")
                        }
                        append(describeTransformerFailure(failure))
                        if (generateSequence<Throwable>(failure) { it.cause }.any { it is android.media.MediaCodec.CodecException }) {
                            append("\n\nThe encoder failed during initialization; this does not identify why the device rejected allocation. No settings were changed. As an optional diagnostic only, you may explicitly choose a lower resolution/bitrate or another advertised codec in Export Settings; a successful retry would not by itself prove which factor mattered.")
                        }
                        append("\n\nBuild commit: ${com.example.BuildConfig.GIT_COMMIT}")
                        append("\nAndroid API: ${Build.VERSION.SDK_INT}; device: ${Build.MANUFACTURER} ${Build.MODEL}")
                        append("\n\n")
                        append(CrashDiagnostics.describeThrowable(diagnosticFailure))
                    }.take(28_000)
                )
            )
        } finally {
            val active = activeExport ?: activeExports[job.jobId]
            activeExports.remove(job.jobId)
            activeMcrawCancellation.remove(job.jobId)
            withContext(NonCancellable) {
                active?.let { current ->
                    runCatching {
                        current.looper.run {
                            if (!succeeded) current.transformer.cancel()
                            current.transformer.removeListener(current.listener)
                        }
                    }
                }
                transformerLooper?.close()
                transformerLooper = null
            }
            mcrawTempDirectory?.deleteRecursively()
            gapTempDirectory?.deleteRecursively()
            if (!succeeded) verifiedOutputPolicy.cleanupStaging(outputFile)
        }
    }

    override fun cancel(jobId: String) {
        activeMcrawCancellation[jobId]?.set(true)
        val active = activeExports[jobId] ?: return
        active.looper.post { runCatching { active.transformer.cancel() } }
    }

    override fun release() {
        activeMcrawCancellation.values.forEach { it.set(true) }
        activeExports.keys.toList().forEach(::cancel)
        projectRef = null
    }

    private fun verifyPlayableMp4(
        outputFile: File,
        expectAudio: Boolean,
        settings: ExportSettings,
        profile: ExportVideoProfile,
        outputColorPlan: ExportColorPlan,
        recordEvidence: (String) -> Unit,
    ) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(outputFile.absolutePath)
            val trackFormats = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            val videoFormats = trackFormats.filter {
                it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            }
            check(videoFormats.size == 1) {
                "Media3 reported success, but the MP4 does not contain exactly one readable video track."
            }
            val videoFormat = videoFormats.single()
            val expectedMime = if (profile == ExportVideoProfile.AVC_8_SDR_709) "video/avc" else "video/hevc"
            check(videoFormat.getString(MediaFormat.KEY_MIME) == expectedMime) { "Exported codec does not match requested $expectedMime profile." }
            val nativeTags = if (NativeColorEngine.isAvailable) runCatching { org.json.JSONObject(NativeColorEngine.nativeProbeFile(outputFile.absolutePath) ?: "{}") }.getOrNull() else null
            if (settings.bitDepth == 10) {
                val profilePresent = videoFormat.containsKey(MediaFormat.KEY_PROFILE)
                val androidProfile = if (profilePresent) videoFormat.getInteger(MediaFormat.KEY_PROFILE).toString() else "unknown(missing)"
                recordEvidence(
                    "output verification requestedBits=${settings.bitDepth} androidProfilePresent=$profilePresent androidProfile=$androidProfile " +
                        "nativeSource=${nativeTags?.optString("evidenceSource", "unavailable") ?: "unavailable"} " +
                        "nativeProfileIdc=${nativeTags?.optInt("codecProfileIdc", 0) ?: 0} " +
                        "nativeLumaDepth=${nativeTags?.optInt("lumaBitDepth", 0) ?: 0} " +
                        "nativeChromaDepth=${nativeTags?.optInt("chromaBitDepth", 0) ?: 0} " +
                        "rawSampleDepth=${nativeTags?.optInt("rawSampleDepth", 0) ?: 0} " +
                        "pixFmt=${nativeTags?.optString("resolvedPixelFormat", "unknown") ?: "unknown"} " +
                        "descriptorDepth=${nativeTags?.optInt("descriptorLumaDepth", 0) ?: 0}/${nativeTags?.optInt("descriptorChromaDepth", 0) ?: 0} " +
                        "spsDepth=${nativeTags?.optInt("spsLumaDepth", 0) ?: 0}/${nativeTags?.optInt("spsChromaDepth", 0) ?: 0} " +
                        "spsFound=${nativeTags?.optBoolean("spsFound", false) ?: false} depthConflict=${nativeTags?.optBoolean("depthConflict", false) ?: false} " +
                        "nativeChromaFormat=${nativeTags?.optInt("chromaFormatIdc", 0) ?: 0} " +
                        "mime=${videoFormat.getString(MediaFormat.KEY_MIME)} " +
                        "dimensions=${videoFormat.getInteger(MediaFormat.KEY_WIDTH)}x${videoFormat.getInteger(MediaFormat.KEY_HEIGHT)} " +
                        "outputFrameRate=${if (videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) videoFormat.getInteger(MediaFormat.KEY_FRAME_RATE) else "unknown"} " +
                        "outputBitrate=${if (videoFormat.containsKey(MediaFormat.KEY_BIT_RATE)) videoFormat.getInteger(MediaFormat.KEY_BIT_RATE) else "unknown"} " +
                        "colorStandard=${if (videoFormat.containsKey(MediaFormat.KEY_COLOR_STANDARD)) videoFormat.getInteger(MediaFormat.KEY_COLOR_STANDARD) else "unknown"} " +
                        "outputLevel=${if (videoFormat.containsKey(MediaFormat.KEY_LEVEL)) videoFormat.getInteger(MediaFormat.KEY_LEVEL) else "unknown"} " +
                        "outputColorFormat=${if (videoFormat.containsKey(MediaFormat.KEY_COLOR_FORMAT)) videoFormat.getInteger(MediaFormat.KEY_COLOR_FORMAT) else "unknown"} " +
                        "colorTransfer=${if (videoFormat.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) videoFormat.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else "unknown"}"
                )
            }
            if (settings.bitDepth == 8) {
                val androidProfile = videoFormat.takeIf { it.containsKey(MediaFormat.KEY_PROFILE) }
                    ?.getInteger(MediaFormat.KEY_PROFILE)
                val expectedProfiles = if (profile == ExportVideoProfile.AVC_8_SDR_709) {
                    setOf(MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline, MediaCodecInfo.CodecProfileLevel.AVCProfileMain, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                } else setOf(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain)
                val hevc = profile == ExportVideoProfile.HEVC_8_SDR_709
                val verdict = classifyEightBitOutputEvidence(
                    androidProfile = androidProfile,
                    expectedAndroidProfiles = expectedProfiles,
                    ffmpegProfileIdc = nativeTags?.optInt("codecProfileIdc", 0)?.takeIf { it > 0 },
                    descriptorLumaDepth = nativeTags?.optInt("descriptorLumaDepth", 0)?.takeIf { it > 0 },
                    descriptorChromaDepth = nativeTags?.optInt("descriptorChromaDepth", 0)?.takeIf { it > 0 },
                    spsLumaDepth = nativeTags?.optInt("spsLumaDepth", 0)?.takeIf { it > 0 },
                    spsChromaDepth = nativeTags?.optInt("spsChromaDepth", 0)?.takeIf { it > 0 },
                    requireHevcSps = hevc,
                    evidenceConflict = nativeTags?.optBoolean("depthConflict", false) == true || nativeTags?.optBoolean("spsMalformed", false) == true || nativeTags?.optBoolean("spsConflicting", false) == true
                )
                recordEvidence("8-bit output verification androidProfile=${androidProfile ?: "unknown"} nativeProfile=${nativeTags?.optInt("codecProfileIdc", 0) ?: 0} pixelFormat=${nativeTags?.optString("resolvedPixelFormat", "unknown") ?: "unknown"} descriptor=${nativeTags?.optInt("descriptorLumaDepth", 0) ?: 0}/${nativeTags?.optInt("descriptorChromaDepth", 0) ?: 0} sps=${nativeTags?.optInt("spsLumaDepth", 0) ?: 0}/${nativeTags?.optInt("spsChromaDepth", 0) ?: 0} verdict=$verdict")
                check(verdict == EightBitEvidenceVerdict.VERIFIED) {
                    when (verdict) {
                        EightBitEvidenceVerdict.MISMATCH -> "The encoded sample depth/profile does not match the requested 8-bit output."
                        EightBitEvidenceVerdict.CONFLICT -> "The encoded 8-bit output has conflicting FFmpeg descriptor/SPS evidence."
                        EightBitEvidenceVerdict.UNKNOWN -> "Could not independently verify the requested 8-bit output depth."
                        EightBitEvidenceVerdict.VERIFIED -> ""
                    }
                }
            }
            if (settings.bitDepth == 10) {
                val androidProfilePresent = videoFormat.containsKey(MediaFormat.KEY_PROFILE)
                val codecProfile = if (androidProfilePresent) videoFormat.getInteger(MediaFormat.KEY_PROFILE) else null
                val expectedProfile = when (profile) {
                    ExportVideoProfile.HEVC_10_HDR10_PQ_2020 -> if (Build.VERSION.SDK_INT >= 29) MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 else 0
                    else -> if (Build.VERSION.SDK_INT >= 24) MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 else 0
                }
                val lumaDepth = nativeTags?.optInt("lumaBitDepth", 0) ?: 0
                val chromaDepth = nativeTags?.optInt("chromaBitDepth", 0) ?: 0
                val bitstreamProfile = nativeTags?.optInt("codecProfileIdc", 0) ?: 0
                val chromaFormat = nativeTags?.optInt("chromaFormatIdc", 0) ?: 0
                val spsFound = nativeTags?.optBoolean("spsFound", false) ?: false
                val spsMalformed = nativeTags?.optBoolean("spsMalformed", false) ?: false
                val spsConflict = nativeTags?.optBoolean("spsConflicting", false) ?: false
                val depthConflict = nativeTags?.optBoolean("depthConflict", false) ?: false
                val spsLumaDepth = nativeTags?.optInt("spsLumaDepth", 0) ?: 0
                val spsChromaDepth = nativeTags?.optInt("spsChromaDepth", 0) ?: 0
                if (spsMalformed || spsConflict || depthConflict) {
                    throw IllegalStateException("Conflicting or malformed encoded-depth evidence: SPS=$spsLumaDepth/$spsChromaDepth, FFmpeg descriptor=$lumaDepth/$chromaDepth, rawSampleDepth=${nativeTags?.optInt("rawSampleDepth", 0) ?: 0}, pixelFormat=${nativeTags?.optString("resolvedPixelFormat", "unknown") ?: "unknown"}.")
                }
                if (!spsFound) throw IllegalStateException("Could not independently read HEVC SPS bit depth from the MP4 configuration; refusing to certify Main10 output.")
                if (spsLumaDepth != 10 || spsChromaDepth != 10) {
                    throw IllegalStateException("HEVC SPS confirms coded depth $spsLumaDepth/$spsChromaDepth, not 10/10; Android profile=$codecProfile does not establish sample depth.")
                }
                val evidence = classifyMain10OutputEvidence(
                    androidProfile = codecProfile,
                    expectedAndroidProfiles = if (expectedProfile == 0) emptySet() else setOf(expectedProfile),
                    ffmpegHevcProfileIdc = bitstreamProfile.takeIf { it != 0 },
                    lumaBitDepth = lumaDepth.takeIf { it != 0 },
                    chromaBitDepth = chromaDepth.takeIf { it != 0 },
                    chromaFormatIdc = chromaFormat.takeIf { it != 0 },
                )
                when (evidence) {
                    Main10EvidenceVerdict.VERIFIED -> Unit
                    Main10EvidenceVerdict.MISMATCH -> throw IllegalStateException(
                        "Confirmed Main10 output mismatch: Android profile=${codecProfile ?: "missing"}, FFmpeg HEVC profile IDC=$bitstreamProfile, luma depth=$lumaDepth, chroma depth=$chromaDepth."
                    )
                    Main10EvidenceVerdict.CONFLICT -> throw IllegalStateException(
                        "Conflicting Main10 output evidence: Android profile=${codecProfile ?: "missing"}, FFmpeg HEVC profile IDC=$bitstreamProfile, luma depth=$lumaDepth, chroma depth=$chromaDepth."
                    )
                    Main10EvidenceVerdict.UNKNOWN -> throw IllegalStateException(
                        "Could not verify Main10 output: Android profile=${codecProfile ?: "missing"}, FFmpeg HEVC profile IDC=$bitstreamProfile, luma depth=$lumaDepth, chroma depth=$chromaDepth, chroma format=$chromaFormat; zero means unavailable/unknown."
                    )
                }
            }
            val expectedTransfer = outputColorPlan.expectedTransferCicp
            val expectedPrimaries = outputColorPlan.expectedPrimariesCicp
            recordEvidence("output color plan expectedCicp primaries=$expectedPrimaries transfer=$expectedTransfer matrix=${outputColorPlan.expectedMatrixCicp} fullRange=${outputColorPlan.expectedFullRange}; intent is not output proof")
            if (expectedTransfer != 0) {
                val ffmpegTransferRaw = nativeTags?.takeIf { it.has("transfer") }?.optInt("transfer")
                val ffmpegPrimariesRaw = nativeTags?.takeIf { it.has("primaries") }?.optInt("primaries")
                val androidTransferRaw = videoFormat.takeIf { it.containsKey(MediaFormat.KEY_COLOR_TRANSFER) }
                    ?.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                val androidPrimariesRaw = videoFormat.takeIf { it.containsKey(MediaFormat.KEY_COLOR_STANDARD) }
                    ?.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                val transferCheck = verifyColorSignal(
                    "transfer", expectedTransfer, ffmpegTransferRaw, androidTransferRaw,
                    androidColorTransferToCicp(androidTransferRaw),
                    androidColorTransferName(androidTransferRaw)
                )
                val primariesCheck = verifyColorSignal(
                    "primaries", expectedPrimaries, ffmpegPrimariesRaw, androidPrimariesRaw,
                    androidColorStandardToCicp(androidPrimariesRaw),
                    androidColorStandardName(androidPrimariesRaw)
                )
                val ffmpegMatrixRaw = nativeTags?.takeIf { it.has("matrix") }?.optInt("matrix")
                val matrixCheck = verifyColorSignal(
                    "matrix", outputColorPlan.expectedMatrixCicp, ffmpegMatrixRaw, null, null,
                    "not exposed as an independent MediaFormat matrix field"
                )
                val ffmpegRangeRaw = nativeTags?.takeIf { it.has("range") }?.optInt("range")
                val androidRangeRaw = videoFormat.takeIf { it.containsKey(MediaFormat.KEY_COLOR_RANGE) }
                    ?.getInteger(MediaFormat.KEY_COLOR_RANGE)
                val rangeCheck = verifyColorSignal(
                    "range (normalized: limited=1, full=2)",
                    if (outputColorPlan.expectedFullRange) 2 else 1,
                    ffmpegRangeToVerification(ffmpegRangeRaw), androidRangeRaw,
                    androidColorRangeToVerification(androidRangeRaw), androidColorRangeName(androidRangeRaw)
                )
                recordEvidence("output signal verification ${transferCheck.diagnostic}; ${primariesCheck.diagnostic}; ${matrixCheck.diagnostic}; ${rangeCheck.diagnostic}")
                check(transferCheck.verdict == ColorSignalVerdict.MATCH) { colorSignalFailure(transferCheck) }
                check(primariesCheck.verdict == ColorSignalVerdict.MATCH) { colorSignalFailure(primariesCheck) }
                check(matrixCheck.verdict == ColorSignalVerdict.MATCH) { colorSignalFailure(matrixCheck) }
                check(rangeCheck.verdict == ColorSignalVerdict.MATCH) { colorSignalFailure(rangeCheck) }
            }
            val encodedWidth = videoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val encodedHeight = videoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            check(encodedWidth == settings.resolutionWidth && encodedHeight == settings.resolutionHeight) {
                "The exported MP4 dimensions ${encodedWidth}x${encodedHeight} do not match the requested ${settings.resolutionWidth}x${settings.resolutionHeight}."
            }
            check(!videoFormat.containsKey(MediaFormat.KEY_DURATION) || videoFormat.getLong(MediaFormat.KEY_DURATION) > 0L) {
                "The exported MP4 video track has no usable duration."
            }
            val videoTrackIndex = trackFormats.indexOf(videoFormat)
            extractor.selectTrack(videoTrackIndex)
            check(hasReadableSample(extractor, videoFormat)) {
                "The exported MP4 video track contains no readable encoded samples."
            }
            if (expectAudio) {
                val audioTrackIndex = trackFormats.indexOfFirst {
                    it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }
                check(audioTrackIndex >= 0) {
                    "Audio was requested, but the exported MP4 contains no readable audio track."
                }
                extractor.unselectTrack(videoTrackIndex)
                val audioFormat = trackFormats[audioTrackIndex]
                extractor.selectTrack(audioTrackIndex)
                check(hasReadableSample(extractor, audioFormat)) {
                    "Audio was requested, but the exported MP4 audio track contains no readable samples."
                }
            }
        } catch (failure: Exception) {
            throw IllegalStateException(
                failure.message?.takeIf(String::isNotBlank)
                    ?: "The output cannot be reopened as a playable MP4.",
                failure
            )
        } finally {
            extractor.release()
        }
    }

    private fun describeTransformerFailure(failure: Throwable): String = buildString {
        if (failure is ExportException) {
            append(failure.errorCodeName)
            append(" (code ")
            append(failure.errorCode)
            append(')')
        }
        failure.message?.takeIf(String::isNotBlank)?.let { message ->
            if (isNotEmpty()) append(": ")
            append(message)
        }
        val causeMessage = failure.cause?.message?.takeIf(String::isNotBlank)
        if (causeMessage != null && causeMessage != failure.message) {
            if (isNotEmpty()) append(" — ")
            append(causeMessage)
        }
        if (isEmpty()) append(failure.javaClass.simpleName)
    }.take(MAX_FAILURE_MESSAGE_LENGTH)

    private fun hasReadableSample(extractor: MediaExtractor, format: MediaFormat): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return extractor.sampleSize > 0L
        val maximumInputSize = runCatching { format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }
            .getOrDefault(0)
            .coerceAtLeast(0)
        val bufferCapacity = maxOf(MIN_SAMPLE_BUFFER_BYTES, maximumInputSize)
            .coerceAtMost(MAX_SAMPLE_BUFFER_BYTES)
        return runCatching {
            extractor.readSampleData(ByteBuffer.allocateDirect(bufferCapacity), 0) > 0
        }.getOrDefault(false)
    }

    private fun collectValidationErrors(settings: ExportSettings, project: TimelineProject): List<String> {
        val errors = mutableListOf<String>()
        val capabilities = getCapabilities()

        if (!capabilities.backendAvailable) errors += "Media3 Transformer is unavailable."
        if (settings.outputFileName.isBlank()) errors += "Enter a file name for the exported MP4."
        val profile = resolveExportVideoProfile(settings)
        if (profile == null) errors += "Unsupported export profile. Choose AVC 8-bit Rec.709, HEVC 8-bit Rec.709, HEVC Main10 10-bit SDR, HLG, or HDR10 PQ."
        if (profile == ExportVideoProfile.HEVC_10_SDR_MAIN10 && !isSdrMain10EffectPathSupported()) {
            errors += SDR_MAIN10_UNSUPPORTED_REASON
        }
        val deviceColor = colorCapabilitySnapshot
        if (settings.bitDepth == 10) {
            if (deviceColor == null || !hasProvableMain10SurfaceSupport(Build.VERSION.SDK_INT, deviceColor.hevcMain10, deviceColor.abgr2101010, deviceColor.yuvP010, deviceColor.surfaceInput)) {
                val cap = deviceColor
                errors += "10-bit HEVC Main10 surface support is not proven (API ${Build.VERSION.SDK_INT}, encoder=${cap?.hardwareHevcEncoderName ?: "none"}, Main10=${cap?.hevcMain10 ?: false}, ABGR10=${cap?.abgr2101010 ?: false}, P010=${cap?.yuvP010 ?: false}, Surface=${cap?.surfaceInput ?: false}); refusing 10-to-8-bit fallback."
            }
            if (settings.exportHDR && (deviceColor == null || !hasProvableHdrSupport(Build.VERSION.SDK_INT, deviceColor.hevcMain10, deviceColor.abgr2101010, deviceColor.hdrEditing))) errors += "HDR export requires Android 13+ and proven HEVC HDR-editing / 10-bit surface support."
            if (settings.colorOutput == com.example.timeline.export.model.ExportColorSettings.ColorOutput.PQ && deviceColor?.hevcMain10Hdr10 != true) errors += "This device cannot prove HEVC Main10 HDR10 encoding support."
        }
        if (settings.container != ExportContainer.MP4) errors += "This export path supports MP4 containers only."
        if (settings.resolutionWidth <= 0 || settings.resolutionHeight <= 0 ||
            settings.resolutionWidth % 2 != 0 || settings.resolutionHeight % 2 != 0
        ) {
            errors += "H.264 output dimensions must be positive, even pixel dimensions."
        }
        if (!isWithinMedia3ResolutionLimit(
                settings.resolutionWidth,
                settings.resolutionHeight,
                maximumLongEdge = capabilities.maxResolutionWidth,
                maximumShortEdge = capabilities.maxResolutionHeight
            )
        ) {
            errors += "The requested output resolution exceeds the supported adapter limit (4K long edge, 2160-pixel short edge)."
        }
        if (settings.frameRate.numerator <= 0 || settings.frameRate.denominator <= 0 ||
            !settings.frameRate.floatValue.isFinite() || settings.frameRate.floatValue > capabilities.maxFps
        ) {
            errors += "The requested output frame rate is invalid or exceeds the adapter limit."
        }
        if (settings.videoBitrate <= 0) errors += "The target video bitrate must be positive."
        if (settings.maxBitrate <= 0) errors += "The maximum video bitrate must be positive."
        else if (settings.maxBitrate != settings.videoBitrate) {
            errors += "This export path exposes one target bitrate only; set maximum bitrate equal to the target bitrate."
        }
        if (settings.includeAudio) {
            if (settings.audioBitrate <= 0) errors += "The target audio bitrate must be positive."
            if (settings.audioSampleRate <= 0) errors += "The AAC sample rate must be positive."
            if (settings.audioChannels !in 1..2) errors += "This export path supports mono or stereo AAC output only."
        }
        if (settings.keyframeInterval !in 1..120) {
            errors += "The H.264 keyframe interval must be between 1 and 120 seconds."
        }
        if (settings.bitrateMode == ExportSettings.BitrateMode.CRF) {
            errors += "CRF bitrate mode is not supported by this Android encoder adapter."
        }
        if (settings.profile != null || settings.level != null) {
            errors += "Custom H.264 profile and level selection is not supported by this export path."
        }
        if (!settings.useOriginalMedia || settings.allowProxyExport) {
            errors += "This export path reads original media only; proxy selection is not implemented."
        }
        if (settings.renderAlpha) errors += "H.264 MP4 export does not support the requested alpha channel."
        if (settings.toneMappingMode != com.example.timeline.export.model.ExportColorSettings.ToneMappingMode.STANDARD && !settings.exportHDR) {
            errors += "Select the standard tone mapping mode for SDR output."
        }
        if (settings.includeWatermark) errors += "Watermark compositing is not supported by this export path yet."
        if (settings.includeAudio && settings.audioCodec != com.example.timeline.export.model.ExportAudioSettings.AudioCodec.AAC) {
            errors += "This export path supports AAC audio only."
        }
        if (settings.includeAudio && settings.normalizeAudio) errors += "Audio normalization is not supported by this export path yet."

        val mainTrack = project.mainLayerTrack()
        val renderEndFrame = project.renderDurationEndFrame()
        if (renderEndFrame <= 0L) {
            errors += "Add at least one enabled video clip before exporting."
        }
        val activeVideoTracks = project.tracks.filter { track ->
            track.type == TrackType.VIDEO && track.isVisible && track.clips.any { it.isEnabled }
        }.sortedWith(compareBy<TimelineTrack> { if (it.id == mainTrack?.id) Int.MIN_VALUE else it.layerZOrder })
        val primaryVideoTrack = mainTrack?.takeIf { it in activeVideoTracks } ?: activeVideoTracks.firstOrNull()
        val enabledVideoClips = activeVideoTracks.flatMap { track ->
            track.clips.filter { it.isEnabled && it.timelineStart < renderEndFrame }
        }
        if (enabledVideoClips.isEmpty()) {
            errors += "At least one enabled clip on a visible video track is required."
        }
        val activeClips = activeVideoTracks.flatMap { track ->
            track.clips.filter { it.isEnabled && it.timelineStart < renderEndFrame }.mapNotNull { clip ->
                project.mediaAssets.firstOrNull { it.assetId == clip.mediaId }
                    ?.let { asset -> ActiveClip(clip, track, asset) }
            }
        }
        if (activeClips.size != enabledVideoClips.size && enabledVideoClips.isNotEmpty()) {
            errors += "One or more active video clips are missing their imported media asset."
        }
        activeClips.forEach { item ->
            val params = effectiveAdjustmentParams(project, project.tracks.indexOf(item.track), item.clip)
            if (requiresAssignedInputLut(params.inputLogProfile, params.lutId)) {
                errors += "${item.asset.displayName}: this LUT_REQUIRED camera Log profile needs an assigned .cube input LUT."
            }
        }

        activeVideoTracks.forEach { track ->
            val orderedClips = track.clips.filter { it.isEnabled && it.timelineStart < renderEndFrame }.sortedBy { it.timelineStart }
            var expectedTimelineStart = 0L
            orderedClips.forEach { clip ->
                if (clip.timelineStart < expectedTimelineStart) {
                    errors += "Overlapping clips, crossfades, and other NLE transitions on a single track are not supported by this cut-and-layer export path."
                }
                expectedTimelineStart = maxOf(expectedTimelineStart, clip.timelineEnd)
            }
        }

        val visibleAudioClips = project.tracks
            .filter { it.type == TrackType.AUDIO && !it.isMuted }
            .flatMap { it.clips.filter { clip -> clip.isEnabled } }
        if (settings.includeAudio && visibleAudioClips.isNotEmpty()) {
            errors += "Separate audio-track clips and audio mixes are not supported when audio is included; turn off Include audio to export a silent video."
        }
        if (project.tracks.any { track ->
                track.type !in setOf(TrackType.VIDEO, TrackType.AUDIO, TrackType.ADJUSTMENT) &&
                    track.clips.any { it.isEnabled }
            }
        ) {
            errors += "Text, nested-sequence, and unsupported overlay tracks are not supported by this export path."
        }
        if (project.tracks.any { track ->
                track.type == TrackType.ADJUSTMENT &&
                    track.clips.any { it.isEnabled && it.type != ClipType.ADJUSTMENT }
            }
        ) {
            errors += "Adjustment tracks may contain only adjustment-layer clips."
        }

        if (project.settings.colorSpace == ProjectColorSpace.LOG_MANAGED && settings.bitDepth != 10) {
            errors += "Log-managed projects require 10-bit HEVC output to preserve precision."
        }

        val projectFps = project.settings.getFpsRational()
        if (projectFps.numerator <= 0 || projectFps.denominator <= 0) {
            errors += "The project frame rate must be valid before exporting."
        }

        var embeddedAudioPresent: Boolean? = null
        val audioFormats = mutableSetOf<Pair<Int, Int>>()
        activeClips.forEach { active ->
            val (clip, track, asset) = active
            val isMcraw = MotionCamRawFormat.isMcrawAsset(asset)
            val isImage = asset.assetType == com.example.timeline.media.MediaAssetType.IMAGE ||
                asset.mimeType.startsWith("image/")
            if (clip.type != ClipType.MEDIA) errors += "Only regular media clips can be exported by this path."
            if (clip.duration <= 0L) errors += "An active video clip has no duration."
            if (!isImage && (!asset.metadata.hasVideo || asset.assetType != com.example.timeline.media.MediaAssetType.VIDEO)) {
                errors += "Every active timeline clip must reference imported video media or a supported still image."
            }
            if (asset.metadata.durationUs <= 0L) errors += "An imported video or still image has no usable duration metadata."
            if (isMcraw) {
                val sourceFrameCount = asset.metadata.durationFramesInSourceRate
                val trimRange = runCatching {
                    framesToUs(clip.sourceIn, projectFps) to framesToUs(clip.sourceOut, projectFps)
                }.getOrNull()
                val sourceFrameRate = asset.metadata.exactFrameRate ?: asset.metadata.estimatedFrameRate
                val sourceFrameRange = if (trimRange != null && sourceFrameRate != null) {
                    mcrawFrameRangeForTimeUs(trimRange.first, trimRange.second, sourceFrameRate)
                } else {
                    null
                }
                if (sourceFrameCount <= 0L || sourceFrameRange == null ||
                    sourceFrameRange.startFrame < 0L || sourceFrameRange.endFrameExclusive > sourceFrameCount
                ) {
                    errors += "The selected MotionCam time range cannot be mapped to source frames inside the decoded recording."
                }
                val rawPixelCount = asset.metadata.width.toLong() * asset.metadata.height.toLong()
                if (asset.metadata.width < 2 || asset.metadata.height < 2 ||
                    rawPixelCount > McrawVideoTranscoder.MAX_SOURCE_RAW_PIXELS
                ) {
                    errors += "MotionCam RAW frames above 24 megapixels or with invalid dimensions are blocked to bound export memory."
                }
                val maximumEdge = min(
                    McrawVideoTranscoder.MAX_RENDER_EDGE,
                    maxOf(settings.resolutionWidth, settings.resolutionHeight)
                )
                val intermediateSize = mcrawRenderSize(
                    sourceWidth = asset.metadata.width,
                    sourceHeight = asset.metadata.height,
                    rotationDegrees = asset.metadata.rotationDegrees,
                    maximumEdge = maximumEdge
                )
                if (maximumEdge < 64 || intermediateSize == null) {
                    errors += "MotionCam RAW dimensions or rotation cannot be rendered to an even-sized H.264 frame."
                } else {
                    diagnosticsStage("backend validation: query MotionCam intermediate encoder")
                    if (!codecSupportProbe.hasMcrawIntermediateEncoder(
                            intermediateSize.width,
                            intermediateSize.height,
                            settings.frameRate.floatValue,
                            settings.videoBitrate
                        )
                    ) {
                        errors += "No Android H.264 encoder with flexible YUV input supports the MotionCam intermediate frame size, frame rate, and bitrate on this device."
                    }
                }
                if (settings.includeAudio && track.id == primaryVideoTrack?.id && !track.isMuted && asset.metadata.hasAudio) {
                    errors += "MotionCam RAW embedded PCM audio is not connected to the H.264/MP4 export path yet; turn off Include audio to export its video."
                }
            }
            if (!isImage && asset.metadata.isVariableFrameRate) {
                errors += "Variable-frame-rate media cannot be conformed to project FPS by this Media3 path yet; export is blocked and the original remains unchanged."
            } else if (!isImage && !asset.metadata.variableFrameRateDetectionComplete) {
                errors += "${asset.displayName}: video timestamp cadence is unverified; use Reanalyze sources in Export details, then review the updated result."
            }
            // MotionCam metadata describes high-bit-depth Bayer sensor samples, not an encoded
            // HDR/log video track. Its explicit bridge develops those samples to 8-bit SDR before
            // Media3 sees them, so the ordinary encoded-video transfer checks do not apply here.
            if (!isMcraw) {
                if (asset.metadata.videoStreams.any { it.isHdr || it.nativeColorTransferCicp == 16 || it.nativeColorTransferCicp == 18 } && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    errors += "HDR-to-SDR export requires Android 10 or newer on this Media3 path."
                }
                if (asset.metadata.videoStreams.any {
                        (it.bitDepth ?: 8) > 8 && !it.isHdr && it.nativeColorTransferCicp != 16 && it.nativeColorTransferCicp != 18 &&
                            it.colorTransfer != MediaFormat.COLOR_TRANSFER_SDR_VIDEO &&
                            it.nativeColorTransferCicp != 1
                    }
                ) {
                    errors += "${asset.displayName}: greater-than-8-bit video has no verified SDR transfer metadata. Reanalyze sources; if still unknown, export remains blocked until an explicitly supported input color interpretation is available."
                }
            }
            if (!isMedia3CompositorTransformSupported(
                    clip.transform,
                    frameWidth = settings.resolutionWidth,
                    frameHeight = settings.resolutionHeight
                )
            ) {
                errors += "This export path supports static position, scale, rotation, flips, anchor, and opacity. Animated transform keyframes, crop, perspective, motion blur, and non-normal blend modes are not supported on this export path."
            }
            if (settings.includeAudio && track.id == primaryVideoTrack?.id && clip.volume != 1f && !track.isMuted) {
                errors += "Per-clip volume changes are not supported by this export path yet."
            }
            val videoTrackIndex = project.tracks.indexOfFirst { it.id == track.id }
            val effectiveAdjustmentParams = effectiveAdjustmentParams(project, videoTrackIndex, clip)
            if (!isImage && !isMcraw) {
                if (asset.metadata.videoStreams.size > 1) {
                    errors += "${asset.displayName}: multiple video tracks are not supported because Media3's selected source track cannot yet be proven to match the analyzed color-evidence track. Export is blocked rather than using another track's color metadata."
                }
                val colorRequirement = ExportColorRequirement.derive(
                    stream = primaryVideoStream(asset.metadata.videoStreams),
                    params = effectiveAdjustmentParams,
                    output = settings.colorOutput
                )
                colorRequirement.exportError()?.let { errors += "${asset.displayName}: $it" }
            }
            if (!isMcraw && asset.metadata.videoStreams.any { it.isLog } &&
                effectiveAdjustmentParams.inputLogProfile == com.example.model.adjustments.LogProfile.NONE
            ) {
                errors += "Log-encoded source video requires an assigned input Log profile before export."
            }
            if (clip.adjustments.enabled) {
                errors += Media3ClipAdjustmentSupport.validationErrors(
                    clip.adjustments.copy(params = effectiveAdjustmentParams)
                )
            } else if (Media3ClipAdjustmentSupport.hasRenderableAdjustments(effectiveAdjustmentParams)) {
                errors += Media3ClipAdjustmentSupport.validationErrors(effectiveAdjustmentParams)
            }

            // Animated clip/node/layer values are evaluated by the shared frame provider below;
            // unsupported blend and Color Match modes still fail validation explicitly.
            if (clip.colorGrade.blendMode != "NORMAL") {
                errors += "Clip color grade blend modes are not supported by this export path yet."
            }
            if (clip.colorGrade.colorMatch != ColorMatchParams()) {
                errors += "Color Match is not supported by this export path yet."
            }
            clip.colorLayers.layers.filter { it.enabled }.forEach { layer ->
                if (layer.grade.blendMode != "NORMAL") {
                    errors += "Color node blend modes are not supported by this export path yet."
                }
                if (layer.grade.colorMatch != ColorMatchParams()) {
                    errors += "Color Match on color nodes is not supported by this export path yet."
                }
            }

            if (clip.sourceIn < 0L || clip.sourceOut < 0L) {
                errors += "Clip trim ranges cannot use negative source frames."
            } else if (projectFps.numerator > 0 && projectFps.denominator > 0) {
                val trimRange = runCatching {
                    framesToUs(clip.sourceIn, projectFps) to framesToUs(clip.sourceOut, projectFps)
                }.getOrNull()
                if (trimRange == null) {
                    errors += "A clip trim range is too large to represent safely."
                } else {
                    val (sourceInUs, sourceOutUs) = trimRange
                    val frameToleranceUs = TimelineFrameMath.microsecondsFromFrames(1L, projectFps)
                        ?.coerceAtLeast(1L)
                    val availableDurationUs = if (isImage) {
                        TimelineFrameMath.microsecondsFromFrames(
                            StillImageDurationPolicy.maximumFrames(projectFps),
                            projectFps
                        ) ?: Long.MAX_VALUE
                    } else asset.metadata.durationUs
                    val maximumSourceUs = frameToleranceUs?.let { tolerance ->
                        try {
                            Math.addExact(availableDurationUs, tolerance)
                        } catch (_: ArithmeticException) {
                            Long.MAX_VALUE
                        }
                    }
                    if (frameToleranceUs == null || maximumSourceUs == null || sourceOutUs <= sourceInUs ||
                        sourceOutUs > maximumSourceUs
                    ) {
                        errors += "A clip trim range is outside the available source duration."
                    }
                }
            }

            // Video frame rates are normalized to the selected output FPS in each edited item
            // using Media3's FrameDropEffect; unlike a global all-sources-must-match guard, this
            // also permits projects containing sources with different native frame rates.
            val sourceUriString = asset.localOriginalUriString?.takeIf { it.isNotBlank() } ?: asset.originalUriString
            if (sourceUriString.isBlank()) errors += "An imported video or still image has no readable source URI."

            if (!isImage && settings.includeAudio && track.id == primaryVideoTrack?.id && !track.isMuted) {
                if (embeddedAudioPresent == null) {
                    embeddedAudioPresent = asset.metadata.hasAudio
                } else if (embeddedAudioPresent != asset.metadata.hasAudio) {
                    errors += "All clips on the exported video sequence must either contain embedded audio or be muted."
                }
                if (asset.metadata.hasAudio && !isMcraw) {
                    if (asset.metadata.audioStreams.size != 1) {
                        errors += "Exactly one embedded audio stream per clip is supported; separate audio editing is not supported."
                    } else {
                        val audio = asset.metadata.audioStreams.single()
                        audioFormats += (audio.sampleRate to audio.channelCount)
                        if (audio.sampleRate != settings.audioSampleRate || audio.channelCount != settings.audioChannels) {
                            errors += "For this export path, AAC sample rate and channels must match every source clip."
                        }
                        if (audio.channelCount !in 1..2) {
                            errors += "Only mono or stereo embedded audio is supported by this export path."
                        }
                    }
                }
            }
        }
        if (settings.includeAudio && audioFormats.size > 1) {
            errors += "Embedded audio formats must use the same sample rate and channel count across all clips; turn off Include audio to export a silent video."
        }
        val primaryVideoClips = activeClips.filter { it.track.id == primaryVideoTrack?.id }
        val includeAudio = shouldIncludeEmbeddedAudio(
            settings = settings,
            trackMuted = primaryVideoTrack?.isMuted ?: true,
            clipHasAudio = primaryVideoClips.filterNot { active ->
                active.asset.assetType == com.example.timeline.media.MediaAssetType.IMAGE ||
                    active.asset.mimeType.startsWith("image/")
            }.map { it.asset.metadata.hasAudio }
        )
        if (settings.includeAudio && primaryVideoTrack?.isMuted == false && primaryVideoClips.isNotEmpty() &&
            primaryVideoClips.filterNot { active ->
                active.asset.assetType == com.example.timeline.media.MediaAssetType.IMAGE ||
                    active.asset.mimeType.startsWith("image/")
            }.none { it.asset.metadata.hasAudio }
        ) {
            errors += "No embedded audio is available; turn off Include audio to export a silent video."
        }
        if (includeAudio) diagnosticsStage("backend validation: query AAC encoder")
        if (includeAudio && !codecSupportProbe.hasAudioEncoder(settings.audioSampleRate, settings.audioChannels, settings.audioBitrate)) {
            errors += "No Android AAC encoder supports the requested source audio format; turn off Include audio to export a silent video."
        }
        if (activeClips.isNotEmpty()) diagnosticsStage("backend validation: query requested video encoder support")
        if (activeClips.isNotEmpty() && !codecSupportProbe.hasVideoEncoder(settings, requireHardware = false)) {
            errors += "No Android ${if (settings.codec == ExportCodec.H265) "H.265 (HEVC)" else "H.264"} encoder supports the requested resolution, frame rate, bitrate, and bitrate mode. Try a lower resolution or bitrate."
        }

        return errors.distinct()
    }

    private fun collectValidationWarnings(settings: ExportSettings, project: TimelineProject): List<String> {
        val warnings = mutableListOf<String>()
        val codecLabel = if (settings.codec == ExportCodec.H265) "H.265 (HEVC)" else "H.264"
        val outputDepth = "${settings.bitDepth}-bit"
        diagnosticsStage("backend validation: distinguish hardware/software video encoder")
        val anyVideoEncoder = codecSupportProbe.hasVideoEncoder(settings, requireHardware = false)
        val hardwareVideoEncoder = codecSupportProbe.hasVideoEncoder(settings, requireHardware = true)
        if (settings.useHardwareEncoder && anyVideoEncoder && !hardwareVideoEncoder) {
            warnings += "No matching hardware $codecLabel encoder was detected; Media3 may use a compatible software encoder, which can be slower."
        } else if (settings.useHardwareEncoder && hardwareVideoEncoder) {
            warnings += "Media3 selects the Android $codecLabel encoder; hardware acceleration remains best-effort."
        } else if (!settings.useHardwareEncoder && anyVideoEncoder) {
            warnings += "Media3 still selects the compatible Android $codecLabel encoder; this setting cannot force software-only encoding."
        }
        val activeAssets = project.tracks
            .filter { it.type == TrackType.VIDEO && it.isVisible }
            .flatMap { track -> track.clips.filter { it.isEnabled } }
            .mapNotNull { clip -> project.mediaAssets.firstOrNull { it.assetId == clip.mediaId } }
        if (activeAssets.any { it.metadata.exactFrameRate == null && it.metadata.estimatedFrameRate != null }) {
            warnings += "One or more source frame rates are estimated from import metadata; verify they are constant-frame-rate."
        }
        if (activeAssets.any { asset -> asset.metadata.videoStreams.any { it.isHdr || it.nativeColorTransferCicp == 16 || it.nativeColorTransferCicp == 18 } } &&
            settings.codec == ExportCodec.H264 && settings.bitDepth == 8 && !settings.exportHDR
        ) {
            warnings += "HDR source detected. Export is currently blocked until this path's HDR-to-SDR or HDR-preserving pixel conversion is validated; no output is emitted."
        }
        if (activeAssets.any { MotionCamRawFormat.isMcrawAsset(it) }) {
            warnings += "MotionCam RAW is developed by the app's lightweight Bayer renderer to 8-bit SDR before $codecLabel encoding; this is not a full camera ISP render or a 10-bit RAW-preserving export."
        }
        if (activeAssets.any { asset ->
                !MotionCamRawFormat.isMcrawAsset(asset) &&
                    asset.metadata.videoStreams.any { (it.bitDepth ?: 8) > 8 && !it.isHdr && it.nativeColorTransferCicp != 16 && it.nativeColorTransferCicp != 18 }
            }
        ) {
            warnings += "Greater-than-8-bit SDR input will be converted to $outputDepth $codecLabel output."
        }
        val mainTrack = project.mainLayerTrack()
        val visibleVideoTracks = project.tracks.filter { track ->
            track.type == TrackType.VIDEO && track.isVisible && track.clips.any { it.isEnabled }
        }.sortedWith(compareBy<TimelineTrack> { if (it.id == mainTrack?.id) Int.MIN_VALUE else it.layerZOrder })
        if (activeAssets.size > 1) {
            val timelineEnd = project.renderDurationEndFrame()
            val baseTrack = mainTrack?.takeIf { it in visibleVideoTracks } ?: visibleVideoTracks.firstOrNull()
            val baseClips = baseTrack?.clips?.filter { it.isEnabled }?.sortedBy { it.timelineStart }.orEmpty()
            val hasBaseGap = baseClips.firstOrNull()?.timelineStart?.let { it > 0L } == true ||
                baseClips.zipWithNext().any { (first, next) -> next.timelineStart > first.timelineEnd } ||
                (baseClips.lastOrNull()?.timelineEnd ?: 0L) < timelineEnd
            if (hasBaseGap) {
                warnings += "Uncovered gaps on the base video track export as black; upper-layer gaps reveal lower tracks."
            }
            warnings += "Crossfades and other NLE transitions are not implemented by this export path."
        }
        return warnings
    }

    private fun coalesceAdjacentNonOverlappingTracks(
        tracks: List<ExportVideoTrackPlan>
    ): List<ExportVideoTrackPlan> {
        val lanes = mutableListOf<ExportVideoTrackPlan>()
        val laneIntervals = mutableListOf<List<Pair<Long, Long>>>()
        tracks.forEachIndexed { index, track ->
            val intervals = track.clips.map { clip ->
                clip.timelineStartFrame to Math.addExact(clip.timelineStartFrame, clip.timelineDurationFrames)
            }
            val previousLane = lanes.lastOrNull()
            val previousIntervals = laneIntervals.lastOrNull()
            if (previousLane != null && previousIntervals != null &&
                trackIntervalsCanShareRenderInput(previousIntervals, intervals)
            ) {
                lanes[lanes.lastIndex] = previousLane.copy(
                    clips = (previousLane.clips + track.clips).sortedBy { it.timelineStartFrame }
                )
                laneIntervals[laneIntervals.lastIndex] = previousIntervals + intervals
            } else {
                lanes += track
                laneIntervals += intervals
            }
        }
        return lanes
    }

    private fun createPlanOrThrow(settings: ExportSettings, project: TimelineProject): ExportPlan {
        val errors = collectValidationErrors(settings, project)
        require(errors.isEmpty()) { errors.joinToString("\n") }
        val mainTrack = project.mainLayerTrack()
        val renderEndFrame = project.renderDurationEndFrame()
        val activeTracks = project.tracks.filter { track ->
            track.type == TrackType.VIDEO && track.isVisible && track.clips.any { it.isEnabled }
        }.sortedWith(compareBy<TimelineTrack> { if (it.id == mainTrack?.id) Int.MIN_VALUE else it.layerZOrder })
        val projectFps = project.settings.getFpsRational()
        val trackPlans = activeTracks.map { track ->
            val projectTrackIndex = project.tracks.indexOfFirst { it.id == track.id }
            val enabledClips = track.clips.filter { it.isEnabled }.sortedBy { it.timelineStart }
            val clipPlans = enabledClips.mapNotNull { originalClip ->
                val allowedDuration = (renderEndFrame - originalClip.timelineStart).coerceAtLeast(0L)
                    .coerceAtMost(originalClip.duration)
                if (allowedDuration <= 0L) return@mapNotNull null
                val timelineClip = if (allowedDuration == originalClip.duration) originalClip else originalClip.copy(
                    sourceOut = Math.addExact(originalClip.sourceIn, allowedDuration)
                )
                val asset = project.mediaAssets.first { it.assetId == timelineClip.mediaId }
                val sourceUriString = asset.localOriginalUriString?.takeIf { it.isNotBlank() } ?: asset.originalUriString
                val parsedUri = Uri.parse(sourceUriString)
                val sourceUri = if (parsedUri.scheme == null) Uri.fromFile(File(sourceUriString)) else parsedUri
                val startPositionUs = framesToUs(timelineClip.sourceIn, projectFps)
                val endPositionUs = framesToUs(timelineClip.sourceOut, projectFps)
                val sourceFrameRange = if (MotionCamRawFormat.isMcrawAsset(asset)) {
                    val sourceFrameRate = asset.metadata.exactFrameRate ?: asset.metadata.estimatedFrameRate
                        ?: error("MotionCam source frame rate is unavailable.")
                    mcrawFrameRangeForTimeUs(startPositionUs, endPositionUs, sourceFrameRate)
                        ?: error("MotionCam clip time range cannot be mapped to source frames.")
                } else {
                    SourceFrameRange(timelineClip.sourceIn, timelineClip.sourceOut)
                }
                val isImage = asset.assetType == com.example.timeline.media.MediaAssetType.IMAGE ||
                    asset.mimeType.startsWith("image/")
                ExportClipPlan(
                    clipId = timelineClip.id,
                    timelineStartFrame = timelineClip.timelineStart,
                    timelineDurationFrames = allowedDuration,
                    sourceUri = sourceUri,
                    sourceStartFrame = sourceFrameRange.startFrame,
                    sourceEndFrameExclusive = sourceFrameRange.endFrameExclusive,
                    startPositionUs = if (isImage) 0L else startPositionUs,
                    endPositionUs = if (isImage) framesToUs(timelineClip.duration, projectFps) else endPositionUs,
                    adjustmentParams = effectiveAdjustmentParams(project, projectTrackIndex, timelineClip).takeIf { params ->
                        Media3ClipAdjustmentSupport.hasRenderableAdjustments(params)
                    },
                    sourceClip = timelineClip,
                    projectTrackIndex = projectTrackIndex,
                    asset = asset,
                    transform = timelineClip.transform,
                    isImage = isImage
                )
            }
            ExportVideoTrackPlan(track.id, clipPlans)
        }
        val allClipPlans = trackPlans.flatMap { it.clips }
        val timelineEndFrame = renderEndFrame
        val totalDurationUs = framesToUs(timelineEndFrame, projectFps)
        val outputFrames = framesAtRate(totalDurationUs, settings.frameRate)
        check(outputFrames > 0L) { "Validated export duration must produce at least one output frame." }
        val primaryTrack = activeTracks.firstOrNull()
        val primaryClips = primaryTrack?.clips?.filter { it.isEnabled }.orEmpty()
        val includeAudio = shouldIncludeEmbeddedAudio(
            settings = settings,
            trackMuted = primaryTrack?.isMuted ?: true,
            clipHasAudio = primaryClips.map { clip ->
                project.mediaAssets.first { it.assetId == clip.mediaId }.metadata.hasAudio
            }
        )
        return ExportPlan(
            tracks = trackPlans,
            outputFrameCount = outputFrames,
            includeAudio = includeAudio,
            hasHdrInput = allClipPlans.any { it.asset.metadata.videoStreams.any { stream -> stream.isHdr || stream.nativeColorTransferCicp == 16 || stream.nativeColorTransferCicp == 18 } },
            sourceColorEvidence = allClipPlans.mapNotNull { clip ->
                primaryVideoStream(clip.asset.metadata.videoStreams)?.let(SourceColorEvidence::from)
            },
            outputColorPlan = ExportColorPlan.from(settings)
        )
    }

    private fun hasAnimatedGrade(project: TimelineProject, clipPlan: ExportClipPlan): Boolean {
        val clip = clipPlan.sourceClip
        if (clip.adjustments.keyframes.isNotEmpty() || clip.colorGrade.keyframes.isNotEmpty() ||
            clip.colorLayers.layers.any { it.enabled && it.grade.keyframes.isNotEmpty() }
        ) return true
        val clipEnd = runCatching { Math.addExact(clip.timelineStart, clip.duration) }.getOrNull() ?: return false
        return project.tracks.withIndex().any { (index, track) ->
            index > clipPlan.projectTrackIndex && track.type == TrackType.ADJUSTMENT &&
                track.clips.any { layer ->
                    layer.isEnabled && layer.type == ClipType.ADJUSTMENT &&
                        layer.timelineStart < clipEnd && clip.timelineStart < layer.timelineEnd &&
                        layer.adjustments.enabled && layer.adjustments.keyframes.isNotEmpty()
                }
        }
    }

    /**
     * Composes the clip's own grade and any visible adjustment clips above its video row.
     * Basic adjustment layers are timeline clips, so the same overlap rule is used by preview
     * and export rather than silently exporting only the source clip's own controls.
     */
    private fun effectiveAdjustmentParams(
        project: TimelineProject,
        videoTrackIndex: Int,
        clip: TimelineClip
    ): VideoAdjustmentParams = GradeEvaluationEngine.evaluateClipWithAdjustmentLayers(
        project = project,
        clip = clip,
        videoTrackIndex = videoTrackIndex,
        clipGradeFrame = clip.sourceIn.coerceAtLeast(0L),
        timelineFrame = clip.timelineStart
    )

    private fun framesToUs(frames: Long, frameRate: Rational): Long {
        require(frames >= 0L && frameRate.numerator > 0 && frameRate.denominator > 0)
        return TimelineFrameMath.microsecondsFromFrames(frames, frameRate)
            ?: throw ArithmeticException("Frame timestamp overflows Long")
    }

    private fun framesAtRate(durationUs: Long, frameRate: com.example.timeline.export.model.ExportFrameRate): Long {
        if (durationUs <= 0L || frameRate.numerator <= 0 || frameRate.denominator <= 0) return 0L
        return TimelineFrameMath.framesFromMicrosecondsCeiling(
            durationUs,
            Rational(frameRate.numerator, frameRate.denominator)
        ) ?: throw ArithmeticException("Export frame count overflows Long")
    }

    private fun progress(
        jobId: String,
        status: ExportJobStatus,
        percent: Int,
        totalFrames: Long,
        startedAtMs: Long,
        stage: String
    ): ExportProgress {
        val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        val fraction = (percent / 100f).coerceIn(0f, 1f)
        val finalizingOrVerifying = stage.contains("finaliz", ignoreCase = true) || stage.contains("verif", ignoreCase = true)
        val remaining = if (fraction > 0f && fraction < 0.99f && !finalizingOrVerifying) {
            ((elapsed / fraction) - elapsed).toLong().coerceAtLeast(0L)
        } else 0L
        // Transformer percent is not a decoded sample/frame counter. Do not present a percentage-
        // derived estimate as exact frame accounting; final stages also hide this row entirely.
        val showFrameCount = !stage.equals("Encoding MP4", ignoreCase = true) && !finalizingOrVerifying
        val rendered = if (finalizingOrVerifying) totalFrames else (totalFrames * fraction).toLong().coerceIn(0L, totalFrames)
        return ExportProgress(
            jobId = jobId,
            status = status,
            progressPercent = percent.toFloat(),
            renderedFrames = if (showFrameCount) rendered else 0L,
            totalFrames = if (showFrameCount) totalFrames else 0L,
            elapsedMs = elapsed,
            estimatedRemainingMs = remaining,
            currentStage = stage
        )
    }

    private companion object {
        const val MCRAW_PREPARE_PROGRESS_PERCENT = 10
        const val PROGRESS_POLL_INTERVAL_MS = 250L
        const val MIN_SAMPLE_BUFFER_BYTES = 4 * 1024 * 1024
        const val MAX_SAMPLE_BUFFER_BYTES = 32 * 1024 * 1024
        const val MAX_FAILURE_MESSAGE_LENGTH = 2_000
    }
}

private data class VideoEncoderQuery(
    val mimeType: String,
    val width: Int,
    val height: Int,
    val frameRate: Float,
    val bitrate: Int,
    val bitrateMode: Int,
    val requireHardware: Boolean
)

private data class AudioEncoderQuery(val sampleRate: Int, val channelCount: Int, val bitrate: Int)
private data class McrawIntermediateEncoderQuery(val width: Int, val height: Int, val frameRate: Float, val bitrate: Int)

private object AndroidMedia3CodecSupportProbe : Media3CodecSupportProbe {
    private val videoEncoderSupportCache = ConcurrentHashMap<VideoEncoderQuery, Boolean>()
    private val audioEncoderSupportCache = ConcurrentHashMap<AudioEncoderQuery, Boolean>()
    private val mcrawEncoderSupportCache = ConcurrentHashMap<McrawIntermediateEncoderQuery, Boolean>()

    override fun hasVideoEncoder(settings: ExportSettings, requireHardware: Boolean): Boolean {
        val bitrateMode = when (settings.bitrateMode) {
            ExportSettings.BitrateMode.CBR -> MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
            ExportSettings.BitrateMode.AUTO,
            ExportSettings.BitrateMode.VBR,
            ExportSettings.BitrateMode.CRF -> MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
        }
        val mimeType = if (settings.codec == ExportCodec.H265) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        val query = VideoEncoderQuery(
            mimeType = mimeType,
            width = settings.resolutionWidth,
            height = settings.resolutionHeight,
            frameRate = settings.frameRate.floatValue,
            bitrate = settings.videoBitrate,
            bitrateMode = bitrateMode,
            requireHardware = requireHardware
        )
        return videoEncoderSupportCache.computeIfAbsent(query) {
            runCatching {
                MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { codecInfo ->
                    codecInfo.isEncoder &&
                        (!query.requireHardware || isHardwareAcceleratedEncoder(codecInfo)) &&
                        codecInfo.supportedTypes.any { it.equals(query.mimeType, true) } &&
                        runCatching {
                            val capabilities = codecInfo.getCapabilitiesForType(query.mimeType)
                            val video = capabilities.videoCapabilities ?: return@runCatching false
                            val encoder = capabilities.encoderCapabilities ?: return@runCatching false
                            video.areSizeAndRateSupported(
                                query.width,
                                query.height,
                                query.frameRate.toDouble()
                            ) && video.bitrateRange.contains(query.bitrate) &&
                                encoder.isBitrateModeSupported(query.bitrateMode)
                        }.getOrDefault(false)
                }
            }.getOrDefault(false)
        }
    }

    private fun isHardwareAcceleratedEncoder(codecInfo: MediaCodecInfo): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            return codecInfo.isHardwareAccelerated
        }
        // Android's software codecs use these stable names; unknown vendor encoders are treated as hardware-capable.
        val name = codecInfo.name.lowercase()
        return !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.contains("software")
    }

    override fun hasMcrawIntermediateEncoder(width: Int, height: Int, frameRate: Float, bitrate: Int): Boolean {
        val query = McrawIntermediateEncoderQuery(width, height, frameRate, bitrate)
        return mcrawEncoderSupportCache.computeIfAbsent(query) {
            McrawVideoTranscoder.hasCompatibleEncoder(query.width, query.height, query.frameRate, query.bitrate)
        }
    }

    override fun hasAudioEncoder(sampleRate: Int, channelCount: Int, bitrate: Int): Boolean {
        val query = AudioEncoderQuery(sampleRate, channelCount, bitrate)
        return audioEncoderSupportCache.computeIfAbsent(query) {
            runCatching {
                MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { codecInfo ->
                    codecInfo.isEncoder && codecInfo.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_AAC, true) } &&
                        runCatching {
                            val capabilities = codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_AUDIO_AAC)
                            val audio = capabilities.audioCapabilities ?: return@runCatching false
                            audio.isSampleRateSupported(query.sampleRate) &&
                                query.channelCount <= audio.maxInputChannelCount &&
                                audio.bitrateRange.contains(query.bitrate)
                        }.getOrDefault(false)
                }
            }.getOrDefault(false)
        }
    }
}
