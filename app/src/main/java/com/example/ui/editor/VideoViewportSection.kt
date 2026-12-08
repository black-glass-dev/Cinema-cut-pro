package com.example.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.timeline.ui.TimelineUiState
import com.example.timeline.engine.preview.TimelinePreviewController
import com.example.timeline.engine.preview.shouldFallbackToFfmpegForUnsupportedSource
import com.example.timeline.engine.preview.shouldFallbackFromMedia3EffectFailure
import com.example.timeline.engine.preview.shouldGenerateAdaptiveProxy
import com.example.timeline.ui.TimelineViewModel
import com.example.ui.editor.viewport.*
import com.example.timeline.ui.viewport.CleanVideoCanvas

private data class HandledPlaybackError(
    val assetId: String?,
    val engineType: com.example.timeline.engine.preview.PreviewEngineType,
    val message: String,
    val category: com.example.timeline.engine.preview.PreviewPlaybackFailureCategory?
)

@Composable
fun VideoViewportSection(
    timelineUiState: TimelineUiState,
    timelineViewModel: TimelineViewModel,
    editorViewModel: EditorViewModel,
    timelinePreviewController: TimelinePreviewController,
    playheadFrame: Long,
    isPlaying: Boolean,
    isSampling: Boolean,
    onColorSampled: (Float, Float, Float) -> Unit,
    onRelinkRequest: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val project = timelineUiState.project
    val settings = project.settings

    val engineType by timelinePreviewController.engineTypeFlow.collectAsState()
    val previewSettings by editorViewModel.previewSettings.collectAsState()
    val currentClip by timelinePreviewController.activeClip.collectAsState()
    val currentAsset by timelinePreviewController.activeAsset.collectAsState()
    val currentProjectAsset = currentClip?.mediaId?.let { mediaId ->
        project.mediaAssets.firstOrNull { it.assetId == mediaId }
    } ?: currentAsset
    val activeSourceIsProxy by timelinePreviewController.activeSourceIsProxy.collectAsState()
    val colorGradingPreviewActive by timelinePreviewController.colorGradingPreviewActiveFlow.collectAsState()
    val playerState by timelinePreviewController.previewEngine.currentState.collectAsState()
    val playerError by timelinePreviewController.previewEngine.currentError.collectAsState()
    val firstFrameRendered by timelinePreviewController.previewEngine.firstFrameRendered.collectAsState()
    val playbackFailureFlow = remember(engineType, timelinePreviewController) {
        timelinePreviewController.previewEngine.currentPlaybackFailure
            ?: kotlinx.coroutines.flow.MutableStateFlow<com.example.timeline.engine.preview.PreviewPlaybackFailure?>(null)
    }
    val playbackFailure by playbackFailureFlow.collectAsState()
    val media3MetricsFlow = remember(engineType, timelinePreviewController) {
        (timelinePreviewController.previewEngine as? com.example.timeline.engine.preview.Media3FallbackPreviewEngine)
            ?.playbackMetrics
            ?: kotlinx.coroutines.flow.MutableStateFlow(com.example.timeline.engine.preview.PreviewPlaybackMetrics())
    }
    val media3Metrics by media3MetricsFlow.collectAsState()
    val automaticProxyRequests = remember(project.id) { mutableSetOf<String>() }
    val attemptedFfmpegFallbackAssets = remember(project.id) { mutableSetOf<String>() }
    val attemptedVideoEffectFallbackAssets = remember(project.id) { mutableSetOf<String>() }
    val attemptedProxyNoFrameFallbacks = remember(project.id) { mutableSetOf<String>() }
    val attemptedDecoderNoFrameFallbacks = remember(project.id) { mutableSetOf<String>() }
    val latestIsPlaying by rememberUpdatedState(isPlaying)

    LaunchedEffect(project) {
        timelinePreviewController.onProjectChanged(project)
    }

    LaunchedEffect(
        previewSettings.autoGenerateProxy,
        previewSettings.previewMode,
        previewSettings.previewResolution,
        project.tracks,
        project.mediaAssets
    ) {
        val maxDimension = previewSettings.previewResolution.proxyMaxDimension ?: return@LaunchedEffect
        if (!previewSettings.autoGenerateProxy ||
            previewSettings.previewMode == com.example.timeline.engine.preview.PreviewMode.COLOR_ACCURATE
        ) return@LaunchedEffect
        val usedVideoAssetIds = project.tracks.asSequence()
            .filter { it.type == com.example.timeline.core.TrackType.VIDEO && it.isVisible }
            .flatMap { it.clips.asSequence() }
            .filter { it.isEnabled }
            .map { it.mediaId }
            .toSet()
        project.mediaAssets.filter { asset ->
            asset.assetId in usedVideoAssetIds && asset.metadata.hasVideo &&
                asset.proxyStatus != com.example.timeline.media.ProxyStatus.GENERATING &&
                asset.proxyStatus != com.example.timeline.media.ProxyStatus.FAILED &&
                maxOf(asset.metadata.width, asset.metadata.height) > maxDimension &&
                (asset.proxyStatus != com.example.timeline.media.ProxyStatus.READY ||
                    maxOf(asset.proxyInfo?.width ?: 0, asset.proxyInfo?.height ?: 0) !=
                    minOf(maxDimension, maxOf(asset.metadata.width, asset.metadata.height)))
        }.forEach { asset ->
            timelineViewModel.generateProxy(asset.assetId, maxDimension)
        }
    }

    // Import metadata cannot predict every device decoder's real-time performance. If Media3
    // reports repeated dropped frames while smooth playback is using the original, generate one
    // proxy for this asset; the existing source resolver switches to it as soon as it is READY.
    LaunchedEffect(
        currentProjectAsset?.assetId,
        currentProjectAsset?.proxyStatus,
        currentProjectAsset?.proxyPlaybackFailure,
        previewSettings.previewMode,
        previewSettings.autoGenerateProxy,
        isPlaying,
        activeSourceIsProxy,
        engineType,
        colorGradingPreviewActive,
        media3Metrics.droppedFramesInLastReport,
        media3Metrics.droppedFrameReportWindowMs
    ) {
        val asset = currentProjectAsset ?: return@LaunchedEffect
        if (!previewSettings.autoGenerateProxy || colorGradingPreviewActive) return@LaunchedEffect
        val shouldGenerate = shouldGenerateAdaptiveProxy(
            previewMode = previewSettings.previewMode,
            engineType = engineType,
            isPlaying = isPlaying,
            isProxySource = activeSourceIsProxy,
            proxyStatus = asset.proxyStatus,
            proxyPlaybackFailure = asset.proxyPlaybackFailure,
            metrics = media3Metrics
        )
        val maxDimension = previewSettings.previewResolution.proxyMaxDimension ?: return@LaunchedEffect
        val requestKey = "${project.id}:${asset.assetId}:$maxDimension"
        if (shouldGenerate && automaticProxyRequests.add(requestKey)) {
            timelineViewModel.generateProxy(asset.assetId, maxDimension)
        }
    }

    val preferProxyPlayback = previewSettings.previewMode !=
        com.example.timeline.engine.preview.PreviewMode.COLOR_ACCURATE &&
        previewSettings.previewResolution != com.example.timeline.engine.preview.PreviewResolution.ORIGINAL
    LaunchedEffect(previewSettings.previewMode, previewSettings.previewResolution, colorGradingPreviewActive) {
        timelinePreviewController.setPreferProxyPlayback(preferProxyPlayback && !colorGradingPreviewActive)
    }

    LaunchedEffect(isPlaying, project, timelinePreviewController, editorViewModel) {
        if (!isPlaying) {
            editorViewModel.playheadFrame.collect { frame ->
                // Dragging the visible timeline cursor can emit one frame per pointer event. Let the
                // player coalesce sub-frame movements instead of forcing an ExoPlayer seek each tick.
                timelinePreviewController.seekToTimelineFrame(project, frame, forceSeek = false)
            }
        }
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            timelinePreviewController.play()
        } else {
            timelinePreviewController.pause()
        }
    }

    DisposableEffect(timelinePreviewController, timelineViewModel) {
        // ChromaProApp owns the shared playhead callback. Keep this viewport-local effect limited
        // to the transport state so it cannot replace or clear the shared callback on disposal.
        timelinePreviewController.onPlaybackEnded = { timelineViewModel.pausePlay() }
        onDispose { timelinePreviewController.onPlaybackEnded = null }
    }

    var handledPlaybackError by remember { mutableStateOf<HandledPlaybackError?>(null) }
    LaunchedEffect(
        currentAsset?.assetId,
        playerError,
        engineType,
        activeSourceIsProxy,
        colorGradingPreviewActive,
        playbackFailure,
        previewSettings.autoFallbackOnFailure
    ) {
        val error = playerError
        val asset = currentAsset
        if (error == null) {
            handledPlaybackError = null
            return@LaunchedEffect
        }
        val errorKey = HandledPlaybackError(asset?.assetId, engineType, error, playbackFailure?.category)
        if (handledPlaybackError == errorKey) return@LaunchedEffect
        handledPlaybackError = errorKey

        val failureIsFromVideoEffects = playbackFailure?.isVideoEffectFailure == true
        val shouldRecordSourceFailure = !colorGradingPreviewActive && !failureIsFromVideoEffects
        val fellBackFromProxy = shouldRecordSourceFailure &&
            asset != null && activeSourceIsProxy &&
            timelinePreviewController.fallbackFromProxy(asset.assetId)
        if (fellBackFromProxy && asset != null) {
            timelineViewModel.markAssetProxyPlaybackFailed(asset.assetId)
        }

        val shouldTryFfmpeg = asset != null && !fellBackFromProxy && shouldFallbackToFfmpegForUnsupportedSource(
            engineType = engineType,
            failureCategory = playbackFailure?.category,
            autoFallbackEnabled = previewSettings.autoFallbackOnFailure,
            isProxySource = activeSourceIsProxy,
            colorGradingPreviewActive = colorGradingPreviewActive,
            fallbackAlreadyAttempted = asset.assetId in attemptedFfmpegFallbackAssets
        )
        val isFallbackEngine = engineType == com.example.timeline.engine.preview.PreviewEngineType.FFMPEG_NATIVE ||
            engineType == com.example.timeline.engine.preview.PreviewEngineType.VLC_NATIVE
        val nativeFallbackWasAlreadyTried = asset?.assetId?.let { assetId ->
            assetId in attemptedFfmpegFallbackAssets || assetId in attemptedDecoderNoFrameFallbacks
        } == true
        when {
            shouldFallbackFromMedia3EffectFailure(
                engineType = engineType,
                failure = playbackFailure,
                autoFallbackEnabled = previewSettings.autoFallbackOnFailure,
                fallbackAlreadyAttempted = asset != null && asset.assetId in attemptedVideoEffectFallbackAssets
            ) && asset != null && attemptedVideoEffectFallbackAssets.add(asset.assetId) -> {
                // An empty setVideoEffects list still installs Media3's graph on affected
                // releases, so replay-cache failures must leave that player instance entirely.
                // LibVLC can preserve video playback even though live GPU grading is unavailable.
                attemptedDecoderNoFrameFallbacks += asset.assetId
                if (com.example.BuildConfig.DEBUG) {
                    android.util.Log.w("VideoViewportSection", "Media3 video-effect pipeline failed; switching to LibVLC")
                }
                timelinePreviewController.setEngineType(com.example.timeline.engine.preview.PreviewEngineType.VLC_NATIVE)
                editorViewModel.updateSelectedEngine(com.example.timeline.engine.preview.PreviewEngineType.VLC_NATIVE)
                if (isPlaying) timelinePreviewController.play()
            }
            shouldTryFfmpeg && asset != null -> {
                attemptedFfmpegFallbackAssets += asset.assetId
                timelinePreviewController.setEngineType(com.example.timeline.engine.preview.PreviewEngineType.FFMPEG_NATIVE)
                editorViewModel.updateSelectedEngine(com.example.timeline.engine.preview.PreviewEngineType.FFMPEG_NATIVE)
                if (isPlaying) timelinePreviewController.play()
            }
            isFallbackEngine && previewSettings.autoFallbackOnFailure && !nativeFallbackWasAlreadyTried -> {
                timelinePreviewController.setEngineType(com.example.timeline.engine.preview.PreviewEngineType.MEDIA3_FALLBACK)
                editorViewModel.updateSelectedEngine(com.example.timeline.engine.preview.PreviewEngineType.MEDIA3_FALLBACK)
                if (isPlaying) timelinePreviewController.play()
            }
            asset != null && !fellBackFromProxy && shouldRecordSourceFailure -> {
                timelineViewModel.markAssetPlaybackFailed(asset.assetId)
            }
        }
    }

    LaunchedEffect(
        timelinePreviewController,
        engineType,
        currentProjectAsset?.assetId,
        currentProjectAsset?.mimeType,
        activeSourceIsProxy,
        playerState,
        firstFrameRendered,
        previewSettings.autoFallbackOnFailure
    ) {
        val asset = currentProjectAsset ?: return@LaunchedEffect
        if (!previewSettings.autoFallbackOnFailure ||
            !asset.mimeType.startsWith("video/") || firstFrameRendered ||
            playerState == com.example.timeline.engine.preview.PreviewState.ERROR
        ) return@LaunchedEffect

        val assetIdAtStart = asset.assetId
        val engineAtStart = timelinePreviewController.previewEngine
        kotlinx.coroutines.delay(4_000L)
        if (
            timelinePreviewController.activeAsset.value?.assetId != assetIdAtStart ||
            timelinePreviewController.previewEngine !== engineAtStart ||
            timelinePreviewController.previewEngine.firstFrameRendered.value ||
            timelinePreviewController.previewEngine.currentState.value == com.example.timeline.engine.preview.PreviewState.ERROR
        ) return@LaunchedEffect

        if (timelinePreviewController.activeSourceIsProxy.value && attemptedProxyNoFrameFallbacks.add(assetIdAtStart)) {
            if (com.example.BuildConfig.DEBUG) android.util.Log.w("VideoViewportSection", "Proxy produced no first frame; retrying the original source")
            if (timelinePreviewController.fallbackFromProxy(assetIdAtStart)) {
                timelineViewModel.markAssetProxyPlaybackFailed(assetIdAtStart)
            }
        } else if (
            engineType == com.example.timeline.engine.preview.PreviewEngineType.MEDIA3_FALLBACK &&
            attemptedDecoderNoFrameFallbacks.add(assetIdAtStart)
        ) {
            if (com.example.BuildConfig.DEBUG) android.util.Log.w("VideoViewportSection", "Media3 produced no first frame; trying LibVLC")
            timelinePreviewController.setEngineType(com.example.timeline.engine.preview.PreviewEngineType.VLC_NATIVE)
            editorViewModel.updateSelectedEngine(com.example.timeline.engine.preview.PreviewEngineType.VLC_NATIVE)
            if (latestIsPlaying) timelinePreviewController.play()
        }
    }

    LaunchedEffect(
        timelinePreviewController,
        engineType,
        currentAsset?.assetId,
        playerState,
        firstFrameRendered,
        previewSettings.autoFallbackOnFailure
    ) {
        val nativeFallbackEngine = engineType == com.example.timeline.engine.preview.PreviewEngineType.FFMPEG_NATIVE ||
            engineType == com.example.timeline.engine.preview.PreviewEngineType.VLC_NATIVE
        val engineAtStart = timelinePreviewController.previewEngine
        val assetIdAtStart = currentAsset?.assetId
        if (
            previewSettings.autoFallbackOnFailure &&
            nativeFallbackEngine &&
            currentAsset?.mimeType?.startsWith("video/") == true &&
            currentAsset?.assetId?.let { it !in attemptedDecoderNoFrameFallbacks } == true &&
            !firstFrameRendered &&
            playerState != com.example.timeline.engine.preview.PreviewState.ERROR
        ) {
            // Some decoder/device combinations stall before emitting an error. Avoid leaving a
            // black viewport indefinitely: give native decode time, then try Media3 hardware decode.
            kotlinx.coroutines.delay(5_000L)
            if (
                timelinePreviewController.previewEngine === engineAtStart &&
                timelinePreviewController.previewEngine.currentState.value != com.example.timeline.engine.preview.PreviewState.ERROR &&
                !timelinePreviewController.previewEngine.firstFrameRendered.value &&
                timelinePreviewController.activeAsset.value?.assetId == assetIdAtStart
            ) {
                if (com.example.BuildConfig.DEBUG) {
                    android.util.Log.d("VideoViewportSection", "Native preview produced no first frame; switching to Media3")
                }
                timelinePreviewController.setEngineType(com.example.timeline.engine.preview.PreviewEngineType.MEDIA3_FALLBACK)
                editorViewModel.updateSelectedEngine(com.example.timeline.engine.preview.PreviewEngineType.MEDIA3_FALLBACK)
                if (latestIsPlaying) timelinePreviewController.play()
            }
        }
    }

    val aspectRatioFloat = (settings.resolutionWidth.toFloat() / settings.resolutionHeight.toFloat())
        .takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${settings.resolutionWidth} × ${settings.resolutionHeight}  ·  ${settings.getFpsRational()} fps",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        // Constrain the canvas from the actual remaining viewport bounds. The previous version
        // used the device screen height when Column measured this child with an unbounded height,
        // which made portrait projects exceed the resize pane and left a huge blank/error area.
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val canvasHeight = minOf(maxHeight, maxWidth / aspectRatioFloat).coerceAtLeast(1.dp)
            val canvasWidth = (canvasHeight * aspectRatioFloat).coerceAtMost(maxWidth)
            CleanVideoCanvas(
                controller = timelinePreviewController,
                project = project,
                currentAsset = currentAsset,
                currentClip = currentClip,
                playheadFrame = playheadFrame,
                isPlaying = isPlaying,
                playerState = playerState,
                playerError = playerError,
                firstFrameRendered = firstFrameRendered,
                isSamplingColor = isSampling,
                onColorSampled = onColorSampled,
                timelineViewModel = timelineViewModel,
                showSafeArea = false,
                showGuideOverlay = false,
                preferProxyPlayback = preferProxyPlayback && !colorGradingPreviewActive,
                proxyMaxDimension = previewSettings.previewResolution.proxyMaxDimension,
                modifier = Modifier.size(canvasWidth, canvasHeight)
            )
        }

        ViewportControlBar(
            isPlaying = isPlaying,
            onTogglePlay = { timelineViewModel.togglePlay() },
            timecodeText = com.example.timeline.core.FrameTimecode.frameToTimecode(
                playheadFrame,
                settings.getFpsRational().toFloat().toInt().coerceAtLeast(1)
            ),
            modifier = Modifier.height(46.dp)
        )
        ViewportStatusCard(
            currentAsset = currentProjectAsset,
                playerError = playerError,
                playbackFailure = playbackFailure,
                engineType = engineType,
                isProxySource = activeSourceIsProxy,
            onRequestProxy = { assetId ->
                previewSettings.previewResolution.proxyMaxDimension?.let { timelineViewModel.generateProxy(assetId, it) }
            },
            onRequestRelink = onRelinkRequest,
            onRetryPlayback = {
                timelinePreviewController.loadProject(project)
                timelinePreviewController.seekToTimelineFrame(project, playheadFrame)
                if (isPlaying) timelinePreviewController.play()
            },
            modifier = Modifier.fillMaxWidth().heightIn(max = 34.dp)
        )
    }
}
