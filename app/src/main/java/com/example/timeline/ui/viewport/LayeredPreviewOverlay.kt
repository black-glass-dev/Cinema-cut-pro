package com.example.timeline.ui.viewport

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineProject
import com.example.timeline.engine.preview.PlayerViewContainer
import com.example.timeline.engine.preview.PreviewEngine
import com.example.timeline.engine.preview.PreviewEngineFactory
import com.example.timeline.engine.preview.PreviewEngineType
import com.example.timeline.engine.preview.PreviewSourceResolver
import com.example.timeline.engine.preview.TimelineFrameResolver
import com.example.timeline.engine.preview.ViewportTransformLayer
import com.example.timeline.engine.preview.PreviewTransformAdapter
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAssetType
import com.example.timeline.media.MotionCamRawFormat
import com.example.timeline.media.MediaResourceCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Renders active video tracks above the Main Layer as independent transparent viewport layers.
 * The controller owns Main playback; these players are muted and synchronized to the same project
 * frame so overlay clips can overlap and compose simultaneously.
 */
@Composable
fun LayeredPreviewOverlay(
    project: TimelineProject,
    playheadFrame: Long,
    isPlaying: Boolean,
    preferProxyPlayback: Boolean = true,
    proxyMaxDimension: Int? = 1280,
    modifier: Modifier = Modifier
) {
    val driverClipId = TimelineFrameResolver.getMainLayerVideoClipAtFrame(project, playheadFrame)?.id
    val layers = remember(project, playheadFrame, driverClipId) {
        TimelineFrameResolver.getVisibleVideoLayersAtFrame(project, playheadFrame)
            .filter { (clip, _) -> clip.id != driverClipId }
            .mapNotNull { (clip, _) ->
                project.mediaAssets.firstOrNull { it.assetId == clip.mediaId }
                    ?.let { asset -> clip to asset }
            }
    }
    Box(modifier = modifier.fillMaxSize()) {
        layers.forEach { (clip, asset) ->
            key(clip.id) {
                if (asset.assetType == MediaAssetType.IMAGE || asset.mimeType.startsWith("image/")) {
                    StillImageLayer(project, clip, asset, playheadFrame)
                } else {
                    VideoLayerPlayer(
                        project, clip, asset, playheadFrame, isPlaying, preferProxyPlayback, proxyMaxDimension
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoLayerPlayer(
    project: TimelineProject,
    clip: TimelineClip,
    asset: MediaAsset,
    playheadFrame: Long,
    isPlaying: Boolean,
    preferProxyPlayback: Boolean,
    proxyMaxDimension: Int?
) {
    val context = LocalContext.current
    val engineType = if (MotionCamRawFormat.isMcrawAsset(asset)) PreviewEngineType.MOTIONCAM_RAW else PreviewEngineType.MEDIA3_FALLBACK
    val engineState = remember(context, clip.id, asset.assetId) {
        mutableStateOf<PreviewEngine?>(PreviewEngineFactory.createEngine(context, engineType))
    }
    val engine = engineState.value
    val disposedState = remember(engineState) { mutableStateOf(false) }
    val retiringEngineState = remember(engineState) { mutableStateOf<PreviewEngine?>(null) }
    val participant = remember(engineState, context, engineType) {
        object : MediaResourceCoordinator.PreviewParticipant {
            override suspend fun suspendForMediaOperation() = withContext(Dispatchers.Main.immediate) {
                if (disposedState.value) {
                    retiringEngineState.value?.awaitReleaseCompletion()
                    return@withContext
                }
                val active = engineState.value ?: return@withContext
                active.pause()
                active.release()
                retiringEngineState.value = active
                active.awaitReleaseCompletion()
                retiringEngineState.value = null
                engineState.value = null
            }
            override suspend fun resumeAfterMediaOperation() = withContext(Dispatchers.Main.immediate) {
                if (!disposedState.value && engineState.value == null) {
                    engineState.value = PreviewEngineFactory.createEngine(context, engineType)
                }
            }
        }
    }
    DisposableEffect(participant) {
        val registration = MediaResourceCoordinator.registerPreviewParticipant(participant)
        onDispose {
            disposedState.value = true
            val retiring = engineState.value
            engineState.value = null
            retiringEngineState.value = retiring
            retiring?.release()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try { retiring?.awaitReleaseCompletion() }
                finally { registration.close() }
            }
        }
    }
    var forceOriginalSource by remember(asset.assetId, proxyMaxDimension) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val source = remember(asset, forceOriginalSource, preferProxyPlayback, proxyMaxDimension) {
        // Match Main's preview resolution for every overlay. Lower-resolution proxies reduce
        // concurrent decoder load; export still resolves every clip to its original source.
        PreviewSourceResolver.resolveSource(
            asset = asset,
            preferProxy = preferProxyPlayback && !forceOriginalSource,
            forceOriginal = forceOriginalSource || !preferProxyPlayback
        )
    }
    val playbackError = engine?.currentError?.collectAsState()?.value
    val fps = project.settings.getFpsRational()
    val sourceFrame = TimelineFrameResolver.resolveSourceFrame(playheadFrame, clip) ?: clip.sourceIn
    val sourcePositionUs = TimelineFrameResolver.convertFrameToMicroseconds(
        sourceFrame,
        fps.numerator,
        fps.denominator
    ) ?: 0L
    val sourcePositionMs = sourcePositionUs / 1_000L

    DisposableEffect(engine) {
        onDispose { engine?.release() }
    }
    LaunchedEffect(asset.assetId, playbackError, source?.isProxy) {
        if (source?.isProxy == true && playbackError != null) {
            forceOriginalSource = true
        }
    }
    LaunchedEffect(engine, source?.uri, source?.mimeType, clip.id) {
        val activeEngine = engine ?: return@LaunchedEffect
        val resolved = source ?: return@LaunchedEffect
        // ExoPlayer requests audio focus by default even when volume is zero. Since the overlay
        // players are silent, their focus request could pause the Main player on Android devices.
        activeEngine.setAudioFocusEnabled(false)
        activeEngine.setVolume(0f)
        activeEngine.setSource(
            source = resolved,
            sourcePositionMs = sourcePositionMs,
            presentationTimeUs = sourcePositionUs,
            forceSeek = true
        )
        if (isPlaying) activeEngine.play() else activeEngine.pause()
    }
    LaunchedEffect(engine, playheadFrame, isPlaying, sourcePositionMs) {
        val activeEngine = engine ?: return@LaunchedEffect
        if (source == null) return@LaunchedEffect
        if (isPlaying) {
            if (!activeEngine.isPlaying) activeEngine.play()
            // Keep overlay decoders playing continuously. Seeking on small frame-to-frame drift
            // can repeatedly flush their codecs and starve Main's decoder during multi-track play.
            // Correct only large synchronization errors; paused scrubbing still seeks exactly.
            val driftUs = sourcePositionUs - activeEngine.currentPositionUs
            if (kotlin.math.abs(driftUs) > 750_000L) activeEngine.seekTo(sourcePositionUs)
        } else {
            activeEngine.pause()
            activeEngine.seekTo(sourcePositionUs)
        }
    }

    engine?.let { activeEngine ->
        PlayerViewContainer(
            previewEngine = activeEngine,
            clipTransform = clip.transform,
            clipAdjustments = clip.adjustments,
            playheadFrame = playheadFrame,
            forceComposeBasicAdjustments = true,
            projectWidth = project.settings.resolutionWidth,
            projectHeight = project.settings.resolutionHeight,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun StillImageLayer(
    project: TimelineProject,
    clip: TimelineClip,
    asset: MediaAsset,
    playheadFrame: Long
) {
    val context = LocalContext.current
    val uriString = asset.localOriginalUriString?.takeIf(String::isNotBlank) ?: asset.originalUriString
    val bitmap by produceState<Bitmap?>(initialValue = null, uriString) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                fun openStream() = if (uri.scheme == "content") {
                    context.contentResolver.openInputStream(uri)
                } else {
                    val path = uri.path ?: uriString
                    File(path).inputStream()
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1920) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
                openStream()?.use { BitmapFactory.decodeStream(it, null, options) }
            }.getOrNull()
        }
    }
    val renderState = remember(clip.transform, playheadFrame) {
        PreviewTransformAdapter.adaptTransformForEngine(
            clip.transform,
            PreviewEngineType.STILL_FRAME,
            playheadFrame
        )
    }
    ViewportTransformLayer(
        renderState = renderState,
        projectWidth = project.settings.resolutionWidth,
        projectHeight = project.settings.resolutionHeight
    ) {
        bitmap?.let { decoded ->
            Image(
                bitmap = decoded.asImageBitmap(),
                contentDescription = asset.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
