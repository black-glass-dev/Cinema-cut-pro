package com.example.timeline.engine.preview

import android.content.Context
import android.net.Uri
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.example.diagnostics.CrashDiagnostics
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.model.adjustments.engine.VideoEffectGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Media3FallbackPreviewEngine(context: Context) : PreviewEngine {
    override val engineType = PreviewEngineType.MEDIA3_FALLBACK

    override val capabilities: PreviewEngineCapabilities = PreviewEngineCapabilities(
        canPlayMovingVideo = true,
        canScrub = true,
        canRenderFirstFrame = true,
        canApplyRealtimeColorGrade = true, // Media3 with custom ExoPlayer video effects
        canApplyBasicAdjustments = true,
        canUseProxy = true,
        currentFailureReason = null
    )

    private val _currentState = MutableStateFlow(PreviewState.IDLE)
    override val currentState: StateFlow<PreviewState> = _currentState.asStateFlow()

    private val _currentError = MutableStateFlow<String?>(null)
    override val currentError: StateFlow<String?> = _currentError.asStateFlow()

    private val _currentPlaybackFailure = MutableStateFlow<PreviewPlaybackFailure?>(null)
    override val currentPlaybackFailure: StateFlow<PreviewPlaybackFailure?> = _currentPlaybackFailure.asStateFlow()

    private val _firstFrameRendered = MutableStateFlow(false)
    override val firstFrameRendered: StateFlow<Boolean> = _firstFrameRendered.asStateFlow()

    private val appContext = context.applicationContext
    private val movieAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()
    @Volatile private var audioFocusEnabled = true
    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext)
        .setRenderersFactory(createMedia3PreviewRenderersFactory(appContext))
        .setHandleAudioBecomingNoisy(true)
        .build()
    private val effectGraph = VideoEffectGraph(appContext)
    private val _playbackMetrics = MutableStateFlow(PreviewPlaybackMetrics())
    val playbackMetrics: StateFlow<PreviewPlaybackMetrics> = _playbackMetrics.asStateFlow()

    // For legacy compat in codebase
    private val _state = MutableStateFlow(PreviewPlayerState())
    val state: StateFlow<PreviewPlayerState> = _state.asStateFlow()

    private var currentUri: String? = null
    private var currentMimeType: String? = null
    @Volatile private var playbackOperation: String = "idle"
    @Volatile private var currentUsingProxy: Boolean = false
    @Volatile private var lastLoadedMimeType: String? = null
    @Volatile private var lastLoadedUri: String? = null
    @Volatile private var lastLoadedWasProxy: Boolean? = null
    private var videoEffectsActive = false
    private var colorGradePreviewMode = false
    private var latestEvaluatedParams: VideoAdjustmentParams = VideoAdjustmentParams.default()
    private var effectFailureFallbackSource: String? = null
    private var recoverableColorTransformDiagnostic: String? = null
    private val released = AtomicBoolean(false)
    private val diagnosticEvents = ArrayDeque<String>()

    private fun recordDiagnostic(reason: String) {
        val safeReason = reason
            .replace(Regex("""(?i)(?:file|content)://[^\\s]+"""), "[media URI]")
            .replace(Regex("""/(?:data|storage|sdcard)/[^\\s,;)]*""", RegexOption.IGNORE_CASE), "[media path]")
            .take(320)
        synchronized(diagnosticEvents) {
            if (diagnosticEvents.size >= 48) diagnosticEvents.removeFirst()
            diagnosticEvents.addLast("${android.os.SystemClock.elapsedRealtime()}ms $safeReason")
        }
    }

    fun copyableDiagnostics(): String {
        val metrics = playbackMetrics.value
        val error = exoPlayer.playerError
        val errorChain = error?.let { root ->
            generateSequence<Throwable>(root) { it.cause }
                .take(8)
                .joinToString(" <- ") { cause -> "${cause.javaClass.simpleName}: ${cause.message.orEmpty()}" }
        }.orEmpty()
            .replace(Regex("""(?i)(?:file|content)://[^\\s]+"""), "[media URI]")
            .replace(Regex("""/(?:data|storage|sdcard)/[^\\s,;)]*""", RegexOption.IGNORE_CASE), "[media path]")
            .take(1200)
        val events = synchronized(diagnosticEvents) { diagnosticEvents.toList() }
        return buildString {
            appendLine("Preview diagnostics (elapsedRealtime timestamps; paths redacted)")
            appendLine("engine=${engineType.name} source=${if (currentUsingProxy) "proxy" else "original/unknown"} operation=$playbackOperation")
            appendLine("gradeUpdates=${metrics.gradeParameterUpdates} redundantSuppressed=${metrics.redundantGradeUpdatesSuppressed} seeks=${metrics.previewSeeks} prepares=${metrics.previewPrepares} firstFrames=${metrics.firstFrameCallbacks} effectInstalls=${metrics.effectGraphInstalls} playerViews=${metrics.playerViewAttachments} releases=${metrics.playerViewReleases}")
            appendLine("currentError=${currentError.value?.take(500) ?: "none"}")
            appendLine("codecError=${errorChain.ifBlank { "none" }}")
            appendLine("recent events:")
            events.forEach { appendLine(it) }
        }.take(3500)
    }

    override var onTimeChanged: ((Long) -> Unit)? = null
    override var onPlaybackEnded: (() -> Unit)? = null

    private var timeTrackerJob: kotlinx.coroutines.Job? = null
    private var pausedGradeRefreshJob: kotlinx.coroutines.Job? = null
    private var lutWarmJob: Job? = null
    private var lutWarmId: String? = null
    private var pausedGradeRefreshPending = false
    private var hasIssuedPausedGradeRefresh = false
    private var lastPausedGradeRefreshMs = 0L
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    init {
        exoPlayer.setAudioAttributes(movieAudioAttributes, /* handleAudioFocus= */ true)
        exoPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                recordDiagnostic("mediaItemTransition reason=$reason sourceProxy=$currentUsingProxy")
                _currentPlaybackFailure.value = null
                _currentError.value = null
                recoverableColorTransformDiagnostic = null
            }

            override fun onRenderedFirstFrame() {
                recordDiagnostic("firstFrame sourceProxy=$currentUsingProxy positionMs=${exoPlayer.currentPosition}")
                if (com.example.BuildConfig.DEBUG) android.util.Log.d("PLAYER_MEDIA3", "onRenderedFirstFrame called")
                _firstFrameRendered.value = true
                _playbackMetrics.update { it.copy(firstFrameCallbacks = it.firstFrameCallbacks + 1L) }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                val failure = exoPlayer.playerError?.let(::toPlaybackFailure)
                if (failure != null) {
                    _currentPlaybackFailure.value = failure
                    _currentError.value = failure.toUserMessage()
                }
                _state.update { it.copy(
                    isReady = playbackState == Player.STATE_READY,
                    error = failure?.toUserMessage() ?: it.error
                )}
                when (playbackState) {
                    Player.STATE_BUFFERING -> _currentState.value = PreviewState.LOADING
                    Player.STATE_READY -> {
                        if (effectFailureFallbackSource == currentUri &&
                            _currentPlaybackFailure.value?.isVideoEffectFailure == true
                        ) {
                            _currentPlaybackFailure.value = null
                            _currentError.value = null
                            _state.update { it.copy(error = null) }
                        }
                        _currentState.value = if (exoPlayer.isPlaying) PreviewState.PLAYING else PreviewState.READY
                        if (pausedGradeRefreshPending && !exoPlayer.isPlaying) requestPausedGradeRefresh()
                    }
                    Player.STATE_ENDED -> {
                        // Emit the final position once; ExoPlayer stops its 30fps tracker as soon
                        // as isPlaying becomes false, but the timeline may still have another clip.
                        _currentState.value = PreviewState.PLAYING
                        onTimeChanged?.invoke(exoPlayer.currentPosition * 1000L)
                        _currentState.value = PreviewState.READY
                        onPlaybackEnded?.invoke()
                    }
                    Player.STATE_IDLE -> {
                        if (exoPlayer.playerError != null) {
                            _currentState.value = PreviewState.ERROR
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    cancelPausedGradeRefresh()
                    _currentState.value = PreviewState.PLAYING
                    startTimeTracker()
                } else {
                    if (exoPlayer.playbackState == Player.STATE_READY) _currentState.value = PreviewState.READY
                    stopTimeTracker()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                recordDiagnostic("playerError code=${error.errorCode} name=${error.errorCodeName} cause=${generateSequence<Throwable>(error) { it.cause }.take(8).joinToString(" <- ") { "${it.javaClass.simpleName}:${it.message.orEmpty()}" }}")
                val failure = toPlaybackFailure(error)
                if (failure.isVideoEffectFailure) {
                    effectFailureFallbackSource = currentUri
                    videoEffectsActive = false
                    cancelPausedGradeRefresh()
                }
                _currentPlaybackFailure.value = failure
                _currentError.value = failure.toUserMessage()
                _state.update { it.copy(error = failure.toUserMessage(), isReady = false, isPlaying = false) }
                _currentState.value = PreviewState.ERROR
                stopTimeTracker()
                CrashDiagnostics.recordHandledFailure(
                    appContext,
                    "Handled Media3 playback failure",
                    failure.failureStage ?: playbackOperation,
                    failure.toDiagnosticReport()
                )
            }
        })
        exoPlayer.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                _playbackMetrics.update {
                    it.copy(
                        videoDecoderName = decoderName,
                        decoderInitializationDurationMs = initializationDurationMs
                    )
                }
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                _playbackMetrics.update {
                    it.copy(
                        droppedVideoFrames = it.droppedVideoFrames + droppedFrames.coerceAtLeast(0),
                        droppedFramesInLastReport = droppedFrames.coerceAtLeast(0).toLong(),
                        droppedFrameReportWindowMs = elapsedMs.coerceAtLeast(0L)
                    )
                }
            }

            override fun onVideoFrameProcessingOffset(
                eventTime: AnalyticsListener.EventTime,
                totalProcessingOffsetUs: Long,
                frameCount: Int
            ) {
                if (frameCount <= 0) return
                val averageOffsetMs = totalProcessingOffsetUs.toDouble()
                    .div(frameCount.toDouble())
                    .div(1_000.0)
                    .toFloat()
                _playbackMetrics.update {
                    it.copy(
                        averageVideoFrameProcessingOffsetMs = averageOffsetMs,
                        processedVideoFrameSamples = it.processedVideoFrameSamples + frameCount,
                        lateFrameProcessingWindows = it.lateFrameProcessingWindows +
                            if (averageOffsetMs < 0f) 1L else 0L
                    )
                }
            }
        })

        // Leave plain playback on ExoPlayer's normal decoder/render path. Calling
        // setVideoEffects(emptyList()) still installs Media3's effects/composition pipeline in
        // current Media3 releases; seeking/replaying through that pipeline can throw
        // "Replaying when enableReplayableCache is set to false" for imported local videos.
        // Attach the GPU effect graph only when the user actually enables a preview effect.
    }

    /** Warm persisted LUT data off the UI/GL thread before expecting the shader cache lookup to succeed. */
    private fun warmLutForPreview(params: VideoAdjustmentParams) {
        val lutId = params.lutId?.takeIf(String::isNotBlank)
        if (lutId == lutWarmId) return
        lutWarmId = lutId
        lutWarmJob?.cancel()
        lutWarmJob = null
        if (lutId == null || released.get()) return

        lutWarmJob = scope.launch(Dispatchers.IO) {
            val result = runCatching {
                com.example.model.colorgrade.lut.LutRepository.ensureLoaded(appContext, lutId)
            }
            withContext(Dispatchers.Main.immediate) {
                if (released.get() || lutWarmId != lutId || latestEvaluatedParams.lutId != lutId) return@withContext
                if (result.getOrNull() == null) {
                    if (com.example.BuildConfig.DEBUG) {
                        android.util.Log.e("Media3PreviewPlayer", "Could not load selected preview LUT id=$lutId", result.exceptionOrNull())
                    }
                    return@withContext
                }
                // The current held frame may have rendered before the async cache warm completed.
                if (!exoPlayer.isPlaying && videoEffectsActive && exoPlayer.playbackState == Player.STATE_READY) {
                    requestPausedGradeRefresh()
                }
            }
        }
    }

    private fun updateVideoEffects(uriString: String, mimeType: String?, params: VideoAdjustmentParams?) {
        val currentParams = params ?: VideoAdjustmentParams.default()
        val shouldActivate = (colorGradePreviewMode || currentParams.hasActivePreviewEffect()) &&
            effectFailureFallbackSource != uriString
        if (shouldActivate) {
            val transformFailure = runCatching {
                com.example.model.adjustments.engine.AdjustmentUniformBinder.validateColorTransform(currentParams)
            }.exceptionOrNull()
            if (transformFailure != null) {
                // Do not publish unsupported params to the GL thread: the matrix exception would
                // otherwise become a player-wide VideoFrameProcessingException. Keep the video
                // visible through the installed graph as ungraded and expose a recoverable message.
                effectGraph.setParams(VideoAdjustmentParams.default())
                val diagnostic = "Color transform unavailable; preview is continuing without grading. ${transformFailure.message ?: transformFailure.javaClass.simpleName}"
                recoverableColorTransformDiagnostic = diagnostic
                _currentError.value = diagnostic
                _state.update { it.copy(error = diagnostic) }
                android.util.Log.w("Media3PreviewPlayer", diagnostic, transformFailure)
                return
            }
        }
        if (recoverableColorTransformDiagnostic != null) {
            recoverableColorTransformDiagnostic = null
            _currentError.value = null
            _state.update { it.copy(error = null) }
        }
        effectGraph.setParams(currentParams)
        if (!shouldActivate || videoEffectsActive) return

        try {
            // Install the effect pipeline lazily, never an empty effects list. Media3 treats even
            // setVideoEffects(emptyList()) as an effects pipeline and local-media seeks may then
            // fail when its replayable cache is disabled. Once installed, just update the shader
            // uniforms; do not switch the pipeline on/off while the item is prepared.
            exoPlayer.setVideoEffects(effectGraph.getEffects())
            videoEffectsActive = true
            recordDiagnostic("effectGraph installed for sourceProxy=$currentUsingProxy")
            _playbackMetrics.update { it.copy(effectGraphInstalls = it.effectGraphInstalls + 1L) }
        } catch (error: Exception) {
            // Do not attempt setVideoEffects(emptyList()) here: Media3 still creates its effects
            // graph for an empty list, so that is not a safe way to recover a failed graph.
            reportVideoEffectFailure(
                uriString = uriString,
                mimeType = mimeType,
                error = error,
                summary = "GPU color grading could not initialize"
            )
        }
    }

    private fun reportVideoEffectFailure(
        uriString: String,
        mimeType: String?,
        error: Exception,
        summary: String
    ) {
        effectFailureFallbackSource = uriString
        videoEffectsActive = false
        cancelPausedGradeRefresh()
        val sourceUri = runCatching { Uri.parse(uriString) }.getOrNull()
        val failure = PreviewPlaybackFailure(
            engineType = engineType,
            uriScheme = sourceUri?.scheme,
            uriAuthority = sourceUri?.authority,
            mimeType = mimeType,
            errorCode = null,
            message = summary,
            causeType = error.javaClass.simpleName,
            causeMessage = sanitizeSourceDetail(error.message, sourceUri),
            category = PreviewPlaybackFailureCategory.PLAYBACK
        )
        _currentPlaybackFailure.value = failure
        _currentError.value = failure.toUserMessage()
        _state.update { it.copy(error = failure.toUserMessage(), isReady = false, isPlaying = false) }
        _currentState.value = PreviewState.ERROR
        stopTimeTracker()
        CrashDiagnostics.recordFailure(
            context = appContext,
            title = "Media3 preview effect failure",
            stage = "paused-frame redraw / video-effect graph",
            error = error
        )
        android.util.Log.e("Media3PreviewPlayer", "$summary; requesting alternate preview engine", error)
    }

    private fun sanitizeSourceDetail(detail: String?, sourceUri: Uri?): String? {
        var sanitized: String = detail ?: return null
        if (sourceUri != null) {
            val scheme = sourceUri.scheme
            val authority = sourceUri.authority
            val safeContext = when {
                scheme.isNullOrBlank() -> "source"
                authority.isNullOrBlank() -> "$scheme URI"
                else -> "$scheme://$authority"
            }
            sourceUri.toString().takeIf(String::isNotBlank)?.let { rawUri ->
                sanitized = sanitized.replace(rawUri, safeContext)
            }
            sourceUri.path?.let { path ->
                if (path.isNotBlank()) sanitized = sanitized.replace(path, "[source path]")
            }
        }
        return sanitized.take(512)
    }

    private fun sanitizeDiagnosticStack(stack: String, sourceUri: Uri?): String {
        var value = stack
        if (sourceUri != null) {
            val safeAuthority = sourceUri.authority?.let { "${sourceUri.scheme}://$it" }
                ?: "${sourceUri.scheme ?: "source"} URI"
            sourceUri.toString().takeIf(String::isNotBlank)?.let { value = value.replace(it, safeAuthority) }
            sourceUri.path?.takeIf(String::isNotBlank)?.let { value = value.replace(it, "[source path]") }
        }
        return value
            .replace(Regex("(?:content|file)://[^\\s,)]+", RegexOption.IGNORE_CASE), "[media-uri]")
            .replace(Regex("/(?:data|storage|sdcard|mnt)/[^\\s,)]+", RegexOption.IGNORE_CASE), "[device-path]")
            .take(18_000)
    }

    private fun toPlaybackFailure(error: PlaybackException): PreviewPlaybackFailure {
        val sourceUri = (currentUri ?: lastLoadedUri)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val cause = generateSequence(error.cause) { it.cause }
            .firstOrNull { nested ->
                val type = nested.javaClass.simpleName.lowercase()
                val message = nested.message.orEmpty().lowercase()
                type.contains("videoframeprocessing") || type.contains("shader") ||
                    message.contains("shader") || message.contains("frame processing")
            } ?: error.cause
        val category = when (error.errorCode) {
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                PreviewPlaybackFailureCategory.UNSUPPORTED_MEDIA
            PlaybackException.ERROR_CODE_DRM_UNSPECIFIED,
            PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
            PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
            PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
            PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR,
            PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
            PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED -> PreviewPlaybackFailureCategory.DRM
            in 2000..2999 -> PreviewPlaybackFailureCategory.SOURCE_ACCESS
            in 4000..4999 -> PreviewPlaybackFailureCategory.DECODER
            in 5000..5999 -> PreviewPlaybackFailureCategory.AUDIO
            else -> PreviewPlaybackFailureCategory.PLAYBACK
        }
        val chain = generateSequence(error as Throwable?) { it.cause }.take(12).toList()
        val chainText = chain.joinToString("\n") { "${it.javaClass.name}: ${sanitizeSourceDetail(it.message, sourceUri).orEmpty()}" }
        val stackText = java.io.StringWriter().also { writer ->
            java.io.PrintWriter(writer).use { error.printStackTrace(it) }
        }.toString()
        val inferredStage = inferPlaybackFailureStage(
            causeChain = chainText,
            stackTrace = stackText,
            operation = playbackOperation,
            playbackEnded = exoPlayer.playbackState == Player.STATE_ENDED,
            buffering = exoPlayer.playbackState == Player.STATE_BUFFERING
        )
        return PreviewPlaybackFailure(
            engineType = engineType,
            uriScheme = sourceUri?.scheme,
            uriAuthority = sourceUri?.authority,
            mimeType = currentMimeType ?: lastLoadedMimeType,
            errorCode = error.errorCode,
            message = sanitizeSourceDetail(error.message, sourceUri) ?: error.javaClass.simpleName,
            causeType = cause?.javaClass?.simpleName,
            causeMessage = sanitizeSourceDetail(cause?.message, sourceUri),
            category = category,
            errorCodeName = error.errorCodeName,
            failureStage = inferredStage,
            causeChain = chainText,
            diagnosticStackTrace = sanitizeDiagnosticStack(stackText, sourceUri),
            operationPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            sourceKind = when {
                currentUri != null && currentUsingProxy -> "proxy"
                currentUri != null -> "original"
                lastLoadedWasProxy == true -> "last source proxy; current source cleared"
                lastLoadedWasProxy == false -> "last source original; current source cleared"
                else -> "unknown"
            },
            fallbackReason = if (chainText.contains("VideoFrameProcessing", ignoreCase = true) ||
                chainText.contains("shader", ignoreCase = true)
            ) "video effect failure; fallback policy may hand off to another engine" else "no fallback reason recorded"
        )
    }

    private fun startTimeTracker() {
        if (timeTrackerJob?.isActive == true) return
        timeTrackerJob = scope.launch {
            while (isActive && exoPlayer.isPlaying) {
                onTimeChanged?.invoke(exoPlayer.currentPosition * 1000L)
                delay(1000 / 30) // 30fps
            }
        }
    }

    private fun stopTimeTracker() {
        timeTrackerJob?.cancel()
        timeTrackerJob = null
    }

    private fun cancelPausedGradeRefresh() {
        pausedGradeRefreshJob?.cancel()
        pausedGradeRefreshJob = null
        pausedGradeRefreshPending = false
        hasIssuedPausedGradeRefresh = false
    }

    /** Refresh the paused frame with a same-position public seek; throttle rapid slider updates. */
    private fun requestPausedGradeRefresh(reason: String = "grade update") {
        val wasPending = pausedGradeRefreshPending
        recordDiagnostic("pausedRefreshRequested reason=$reason playing=${exoPlayer.isPlaying} ready=${exoPlayer.playbackState == Player.STATE_READY} effects=$videoEffectsActive coalesced=$wasPending")
        pausedGradeRefreshPending = true
        if (exoPlayer.isPlaying || !videoEffectsActive || exoPlayer.playbackState != Player.STATE_READY || released.get()) return

        val now = android.os.SystemClock.elapsedRealtime()
        val firstRefresh = !hasIssuedPausedGradeRefresh
        hasIssuedPausedGradeRefresh = true
        val waitMs = if (!wasPending && now - lastPausedGradeRefreshMs >= 80L) 0L
            else pausedGradeRefreshDelayMs(firstRefresh, now - lastPausedGradeRefreshMs)
        pausedGradeRefreshJob?.cancel()
        pausedGradeRefreshJob = null

        val redraw = {
            pausedGradeRefreshJob = null
            if (!released.get() && !exoPlayer.isPlaying && pausedGradeRefreshPending &&
                exoPlayer.playbackState == Player.STATE_READY
            ) {
                try {
                    val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val previousSeekParameters = exoPlayer.seekParameters
                    try {
                        // The default CLOSEST_SYNC policy can jump a paused 4K source back to a
                        // distant keyframe. Repeated slider refreshes then restart a long decode
                        // before a graded frame reaches the surface. Keep the same source and
                        // playback position, but force this one refresh to target the held frame.
                        exoPlayer.setSeekParameters(SeekParameters.EXACT)
                        recordDiagnostic("exactSeek reason=paused-grade-refresh positionMs=$positionMs")
                        _playbackMetrics.update { it.copy(previewSeeks = it.previewSeeks + 1L) }
                        exoPlayer.seekTo(positionMs)
                    } finally {
                        exoPlayer.setSeekParameters(previousSeekParameters)
                    }
                    pausedGradeRefreshPending = false
                    lastPausedGradeRefreshMs = android.os.SystemClock.elapsedRealtime()
                    if (com.example.BuildConfig.DEBUG) {
                        android.util.Log.d("Media3PreviewPlayer", "Issued paused-grade exact refresh at ${positionMs}ms")
                    }
                } catch (error: Exception) {
                    val uri = currentUri
                    if (uri != null) {
                        reportVideoEffectFailure(
                            uriString = uri,
                            mimeType = currentMimeType,
                            error = error,
                            summary = "GPU color grading frame redraw failed"
                        )
                    } else if (com.example.BuildConfig.DEBUG) {
                        android.util.Log.w("Media3PreviewPlayer", "Paused-frame grade redraw failed without an active source", error)
                    }
                }
            }
        }

        if (waitMs == 0L) redraw()
        else pausedGradeRefreshJob = scope.launch {
            delay(waitMs)
            redraw()
        }
    }

    override fun setSurface(surface: Surface?) {
        if (!released.get()) exoPlayer.setVideoSurface(surface)
    }

    /** Called by PlayerViewContainer to make AndroidView lifecycle churn visible in Diag. */
    fun recordPlayerViewAttachment() {
        recordDiagnostic("playerView attached")
        _playbackMetrics.update { it.copy(playerViewAttachments = it.playerViewAttachments + 1L) }
    }

    fun recordPlayerViewRelease() {
        recordDiagnostic("playerView released")
        _playbackMetrics.update { it.copy(playerViewReleases = it.playerViewReleases + 1L) }
    }

    override fun setColorGradePreviewMode(enabled: Boolean) {
        if (released.get() || colorGradePreviewMode == enabled) return
        colorGradePreviewMode = enabled
        val uri = currentUri ?: return
        val wasActive = videoEffectsActive
        updateVideoEffects(uri, currentMimeType, latestEvaluatedParams)
        if (!wasActive && videoEffectsActive && !exoPlayer.isPlaying &&
            exoPlayer.playbackState == Player.STATE_READY
        ) {
            // Changing the effect list while paused may not redraw the held decoder frame.
            // Use the same coalesced EXACT-seek redraw path as slider changes: the default sync
            // seek can otherwise jump away from the current frame, and a second implementation
            // here used to bypass refresh throttling/lifecycle cancellation.
            cancelPausedGradeRefresh()
            requestPausedGradeRefresh()
        }
    }

    override fun updatePreviewGrade(evaluatedParams: VideoAdjustmentParams) {
        if (released.get()) return
        _playbackMetrics.update { it.copy(gradeParameterUpdates = it.gradeParameterUpdates + 1L) }
        // Project state can re-emit an identical evaluated grade during slider/Compose updates.
        // Replacing the same uniforms is unnecessary, and on a paused Media3 frame the redraw path
        // below is an actual seek. Suppress this no-op so identical snapshots cannot churn decode.
        if (isRedundantPreviewGrade(latestEvaluatedParams, evaluatedParams)) {
            _playbackMetrics.update {
                it.copy(redundantGradeUpdatesSuppressed = it.redundantGradeUpdatesSuppressed + 1L)
            }
            warmLutForPreview(evaluatedParams)
            return
        }
        latestEvaluatedParams = evaluatedParams
        warmLutForPreview(evaluatedParams)
        val uri = currentUri ?: return
        updateVideoEffects(uri, currentMimeType, evaluatedParams)
        recordDiagnostic("gradeApplied playing=${exoPlayer.isPlaying} ready=${exoPlayer.playbackState == Player.STATE_READY} sourceProxy=$currentUsingProxy")
        if (!exoPlayer.isPlaying && videoEffectsActive && exoPlayer.playbackState == Player.STATE_READY) {
            requestPausedGradeRefresh("parameter update")
        }
    }

    override fun loadMedia(
        uriString: String,
        useProxy: Boolean,
        sourcePositionMs: Long,
        evaluatedParams: VideoAdjustmentParams?,
        presentationTimeUs: Long,
        forceSeek: Boolean,
        mimeType: String?
    ) {
        if (released.get()) return
        val safePositionMs = sourcePositionMs.coerceAtLeast(0L)
        playbackOperation = if (currentUri == uriString) "seek / source update" else "source open"
        val previousSourceWasProxy = currentUsingProxy
        currentUsingProxy = useProxy
        recordDiagnostic("loadMedia reason=${if (currentUri == uriString) "same-source-update" else "source-change"} proxy=$useProxy previousProxy=$previousSourceWasProxy positionMs=$safePositionMs forceSeek=$forceSeek")
        lastLoadedWasProxy = useProxy
        latestEvaluatedParams = evaluatedParams ?: VideoAdjustmentParams.default()
        warmLutForPreview(latestEvaluatedParams)
        val normalizedMimeType = mimeType?.substringBefore(';')?.trim()?.takeIf(String::isNotBlank)
        lastLoadedMimeType = normalizedMimeType
        lastLoadedUri = uriString
        if (com.example.BuildConfig.DEBUG) {
            android.util.Log.d("PLAYER_MEDIA3", "Loading ${normalizedMimeType ?: "unknown media"} at $safePositionMs ms; proxy=$useProxy")
        }

        if (currentUri != uriString) effectFailureFallbackSource = null
        val sameSource = currentUri == uriString && currentMimeType == normalizedMimeType
        if (sameSource && exoPlayer.playerError == null) {
            // Keep the graph detached outside the color panel when no grade is active. While the
            // panel is open, keep it attached so paused-frame slider updates only change uniforms.
            updateVideoEffects(uriString, normalizedMimeType, latestEvaluatedParams)
            val isPlaying = exoPlayer.isPlaying
            val positionDeltaMs = kotlin.math.abs(exoPlayer.currentPosition - safePositionMs)
            // Project/grade state can change many times per second while playing. Only seek for
            // a real playhead jump then; routine slider updates just replace shader uniforms.
            val positionNeedsSeek = shouldSeekPreviewPosition(
                positionDeltaMs = positionDeltaMs,
                isPlaying = isPlaying,
                forceSeek = forceSeek
            )
            val needsPausedGradeRefresh = !isPlaying && evaluatedParams != null
            if (positionNeedsSeek) {
                cancelPausedGradeRefresh()
                _playbackMetrics.update { it.copy(previewSeeks = it.previewSeeks + 1L) }
                exoPlayer.seekTo(safePositionMs)
                lastPausedGradeRefreshMs = android.os.SystemClock.elapsedRealtime()
            } else if (needsPausedGradeRefresh) {
                // Coalesce high-frequency slider updates to at most ~30 paused-frame redraws/sec.
                // The shader parameters update immediately; the redraw uses the latest values.
                requestPausedGradeRefresh()
            }
            val isReady = exoPlayer.playbackState == Player.STATE_READY
            _state.update { it.copy(usingProxy = useProxy, isReady = isReady) }
            if (isReady) {
                _currentState.value = if (exoPlayer.isPlaying) PreviewState.PLAYING else PreviewState.READY
            }
            return
        }
        cancelPausedGradeRefresh()
        lastPausedGradeRefreshMs = 0L
        _playbackMetrics.value = PreviewPlaybackMetrics()
        _currentState.value = PreviewState.LOADING
        currentUri = uriString
        currentMimeType = normalizedMimeType
        _currentError.value = null
        _currentPlaybackFailure.value = null
        _firstFrameRendered.value = false
        _state.update { it.copy(error = null, usingProxy = useProxy, isReady = false) }
        // The GlEffect reads these values on Media3's GL thread; non-default grades opt into it.
        updateVideoEffects(uriString, normalizedMimeType, latestEvaluatedParams)

        try {
            val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(uriString))
            normalizedMimeType?.let(mediaItemBuilder::setMimeType)
            exoPlayer.setMediaItem(mediaItemBuilder.build(), safePositionMs)
            recordDiagnostic("prepare sourceProxy=$useProxy positionMs=$safePositionMs mime=${normalizedMimeType ?: "unknown"}")
            _playbackMetrics.update { it.copy(previewPrepares = it.previewPrepares + 1L) }
            exoPlayer.prepare()
        } catch (error: Exception) {
            val sourceUri = runCatching { Uri.parse(uriString) }.getOrNull()
            val failure = PreviewPlaybackFailure(
                engineType = engineType,
                uriScheme = sourceUri?.scheme,
                uriAuthority = sourceUri?.authority,
                mimeType = normalizedMimeType,
                errorCode = null,
                message = "Media source could not be opened",
                causeType = error.javaClass.simpleName,
                causeMessage = sanitizeSourceDetail(error.message, sourceUri),
                category = if (sourceUri?.scheme == "content" || sourceUri?.scheme == "file") {
                    PreviewPlaybackFailureCategory.SOURCE_ACCESS
                } else {
                    PreviewPlaybackFailureCategory.PLAYBACK
                }
            )
            _currentPlaybackFailure.value = failure
            _currentError.value = failure.toUserMessage()
            _state.update { it.copy(error = failure.toUserMessage(), isReady = false, isPlaying = false) }
            _currentState.value = PreviewState.ERROR
            stopTimeTracker()
        }
    }

    fun clearMedia() {
        if (released.get()) return
        cancelPausedGradeRefresh()
        currentUri = null
        currentMimeType = null
        effectFailureFallbackSource = null
        // Keep the player pipeline unchanged between media items; see updateVideoEffects().
        effectGraph.setParams(VideoAdjustmentParams.default())
        warmLutForPreview(VideoAdjustmentParams.default())
        _currentError.value = null
        _currentPlaybackFailure.value = null
        _firstFrameRendered.value = false
        exoPlayer.clearMediaItems()
        _state.update { it.copy(error = null, usingProxy = false, isReady = false, isPlaying = false) }
        _currentState.value = PreviewState.IDLE
    }

    override fun play() {
        if (released.get()) return
        cancelPausedGradeRefresh()
        recordDiagnostic("play request sourceProxy=$currentUsingProxy positionMs=${exoPlayer.currentPosition}")
        if (currentUri != null) exoPlayer.play()
    }

    override fun pause() {
        if (!released.get()) {
            recordDiagnostic("pause request sourceProxy=$currentUsingProxy positionMs=${exoPlayer.currentPosition}")
            exoPlayer.pause()
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) pause() else play()
    }

    override fun seekTo(timeUs: Long) {
        if (released.get()) return
        cancelPausedGradeRefresh()
        _playbackMetrics.update { it.copy(previewSeeks = it.previewSeeks + 1L) }
        exoPlayer.seekTo((timeUs.coerceAtLeast(0L)) / 1000L)
    }

    override fun setPlaybackSpeed(speed: Float) {
        require(speed.isFinite() && speed > 0f) {
            "Playback speed must be finite and greater than zero."
        }
        if (!released.get()) exoPlayer.setPlaybackSpeed(speed)
    }

    override fun setVolume(volume: Float) {
        if (released.get()) return
        exoPlayer.volume = if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f
    }

    override fun setAudioFocusEnabled(enabled: Boolean) {
        if (released.get() || audioFocusEnabled == enabled) return
        audioFocusEnabled = enabled
        exoPlayer.setAudioAttributes(movieAudioAttributes, /* handleAudioFocus= */ enabled)
    }

    override fun setResolutionFallback(resolutionMode: String) {
        // Resolution selection is handled by the timeline's proxy/source policy.
    }

    override fun release() {
        if (!released.compareAndSet(false, true)) return
        onTimeChanged = null
        onPlaybackEnded = null
        cancelPausedGradeRefresh()
        stopTimeTracker()
        scope.cancel()
        exoPlayer.release()
        effectGraph.release()
        _currentState.value = PreviewState.IDLE
    }

    override val currentPositionUs: Long
        get() = if (released.get()) 0L else exoPlayer.currentPosition.coerceAtLeast(0L) * 1000L
    override val durationUs: Long
        get() = if (released.get()) 0L else exoPlayer.duration.takeIf { it >= 0L }?.times(1000L) ?: 0L
    override val isPlaying: Boolean get() = !released.get() && exoPlayer.isPlaying
}
