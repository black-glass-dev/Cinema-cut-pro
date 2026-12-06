package com.example.timeline.ui.viewport

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.transform.ClipTransform
import com.example.timeline.engine.preview.TimelineFrameResolver
import com.example.timeline.engine.preview.TimelinePreviewController
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAvailabilityStatus
import com.example.timeline.media.MediaErrorStatus
import com.example.timeline.media.PreviewStatus
import com.example.timeline.media.ProxyStatus
import com.example.timeline.ui.TimelineViewModel
import kotlinx.coroutines.launch

@androidx.media3.common.util.UnstableApi
@Composable
fun CleanVideoCanvas(
    controller: TimelinePreviewController,
    project: TimelineProject,
    currentAsset: MediaAsset?,
    currentClip: TimelineClip?,
    playheadFrame: Long,
    isPlaying: Boolean,
    playerState: com.example.timeline.engine.preview.PreviewState,
    playerError: String?,
    firstFrameRendered: Boolean = false,
    isSamplingColor: Boolean,
    onColorSampled: (Float, Float, Float) -> Unit,
    timelineViewModel: TimelineViewModel,
    showSafeArea: Boolean,
    showGuideOverlay: Boolean,
    preferProxyPlayback: Boolean = true,
    proxyMaxDimension: Int? = 1280,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val timelineState by timelineViewModel.uiState.collectAsState()
    val failureFlow = remember(controller.previewEngine) {
        controller.previewEngine.currentPlaybackFailure
            ?: kotlinx.coroutines.flow.MutableStateFlow<com.example.timeline.engine.preview.PreviewPlaybackFailure?>(null)
    }
    val playbackFailure by failureFlow.collectAsState()
    val isVideoEffectFailure = playbackFailure?.isVideoEffectFailure == true
    val effectiveTransform = currentClip?.transform ?: ClipTransform()

    val aspectRatioFloat = project.settings.resolutionWidth.toFloat() / project.settings.resolutionHeight.toFloat()
    val projectBgColor = try {
         Color(android.graphics.Color.parseColor(project.settings.canvasBackgroundColor))
    } catch (e: Exception) {
         Color.Black
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(isSamplingColor) {
                detectTapGestures { offset ->
                    if (isSamplingColor) {
                        val x = offset.x / size.width.toFloat()
                        val y = offset.y / size.height.toFloat()
                        scope.launch {
                            val bitmap = controller.extractCurrentFrameBitmap()
                            if (bitmap != null) {
                                val px = (x * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                                val py = (y * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                                val pixel = bitmap.getPixel(px, py)
                                val r = android.graphics.Color.red(pixel) / 255f
                                val g = android.graphics.Color.green(pixel) / 255f
                                val b = android.graphics.Color.blue(pixel) / 255f
                                onColorSampled(r, g, b)
                            }
                        }
                    } else {
                        timelineViewModel.togglePlay()
                    }
                }
            }
    ) {
        ProjectCanvas(
            projectBackgroundColor = projectBgColor,
            aspectRatio = aspectRatioFloat,
            modifier = Modifier.fillMaxSize()
        ) {
            if (currentAsset != null && currentClip != null) {
                val isReady = playerState == com.example.timeline.engine.preview.PreviewState.READY || playerState == com.example.timeline.engine.preview.PreviewState.PLAYING
                val isMcraw = com.example.timeline.media.MotionCamRawFormat.isMcrawAsset(currentAsset)
                val hasProxy = currentAsset.proxyStatus == ProxyStatus.READY && currentAsset.proxyPlaybackFailure.isNullOrBlank()
                // A conservative import probe is not proof that Media3 will fail on this device.
                // Always let the main decoder attempt the source while the poster is shown; forcing
                // a poster solely because proxy generation failed permanently froze otherwise
                // playable main-track clips while independent overlay players kept moving.
                val needsStillFrame = com.example.timeline.engine.preview.shouldUseStillFrameFallback(
                    isRawAsset = isMcraw,
                    playerReady = isReady,
                    previewStatus = currentAsset.previewStatus,
                    playerError = playerError,
                    isVideoEffectFailure = isVideoEffectFailure
                )

                val isDirectFailed = currentAsset.previewStatus == PreviewStatus.DIRECT_FAILED_RUNTIME || (hasProxy && currentAsset.previewStatus == PreviewStatus.NOT_TESTED)
                val stillFrameUri = currentAsset.localOriginalUriString?.takeIf(String::isNotBlank)
                    ?: currentAsset.originalUriString
                val fallbackStillFrameUri = currentAsset.proxyInfo?.uriString
                    ?.takeIf { currentAsset.proxyStatus == ProxyStatus.READY && it != stillFrameUri }
                val stillFrameTimeUs = TimelineFrameResolver.resolveSourceFrame(playheadFrame, currentClip)
                    ?.let { sourceFrame ->
                        val fps = project.settings.getFpsRational()
                        TimelineFrameResolver.convertFrameToMicroseconds(sourceFrame, fps.numerator, fps.denominator)
                    }
                val showPosterUntilVideoFrame = !isMcraw &&
                    currentAsset.mimeType.startsWith("video/") &&
                    !firstFrameRendered &&
                    playerError == null

                if (currentAsset.mediaAvailabilityStatus == MediaAvailabilityStatus.MISSING_NEEDS_RELINK || currentAsset.mediaErrorStatus != MediaErrorStatus.NONE) {
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                } else if (isDirectFailed && hasProxy) {
                    com.example.timeline.engine.preview.PlayerViewContainer(
                        previewEngine = controller.previewEngine,
                        clipTransform = effectiveTransform,
                        clipAdjustments = currentClip.adjustments,
                        playheadFrame = playheadFrame,
                        onSwitchEngine = { type -> controller.setEngineType(type) },
                        projectWidth = project.settings.resolutionWidth,
                        projectHeight = project.settings.resolutionHeight,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (needsStillFrame) {
                    if (stillFrameTimeUs != null) {
                        StillFrameFallback(
                            uriString = stillFrameUri,
                            fallbackUriString = fallbackStillFrameUri,
                            timeUs = stillFrameTimeUs,
                            project = project,
                            projectFrame = playheadFrame,
                            clipTransform = effectiveTransform,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                    }
                } else {
                    com.example.timeline.engine.preview.PlayerViewContainer(
                        previewEngine = controller.previewEngine,
                        clipTransform = effectiveTransform,
                        clipAdjustments = currentClip.adjustments,
                        playheadFrame = playheadFrame,
                        onSwitchEngine = { type -> controller.setEngineType(type) },
                        projectWidth = project.settings.resolutionWidth,
                        projectHeight = project.settings.resolutionHeight,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Keep a real decoded poster over the black video surface until the selected
                // decoder emits its first frame. This avoids the indefinite black preview shown
                // in the user's screenshots while the source/proxy is opening.
                if (!needsStillFrame && showPosterUntilVideoFrame && stillFrameTimeUs != null) {
                    StillFrameFallback(
                        uriString = stillFrameUri,
                        fallbackUriString = fallbackStillFrameUri,
                        timeUs = stillFrameTimeUs,
                        project = project,
                        projectFrame = playheadFrame,
                        clipTransform = effectiveTransform,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (isMcraw && playerError != null && currentAsset.mediaErrorStatus == MediaErrorStatus.NONE) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.82f)),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Text(
                            text = "MotionCam RAW preview unavailable\n\n$playerError",
                            color = Color.White,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }


                MotionPathRenderer(
                    clip = currentClip,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
            }
        }

        LayeredPreviewOverlay(
            project = project,
            playheadFrame = playheadFrame,
            isPlaying = isPlaying,
            preferProxyPlayback = preferProxyPlayback,
            proxyMaxDimension = proxyMaxDimension,
            modifier = Modifier.fillMaxSize()
        )

        val selectedClipId = timelineState.selectedClipId
        val selectedTransformClip = selectedClipId?.let { id ->
            // VIDEO tracks contain both still-image and video clips. Include Main as well as
            // overlays so the same on-canvas move/scale controls work for either source type.
            project.tracks.asSequence()
                .filter { it.type == com.example.timeline.core.TrackType.VIDEO && it.isVisible }
                .flatMap { track -> track.clips.asSequence() }
                .firstOrNull { it.id == id && it.isEnabled }
                ?.takeIf { clip ->
                    clip.timelineStart <= playheadFrame && playheadFrame < clip.timelineEnd &&
                        project.mediaAssets.any { it.assetId == clip.mediaId }
                }
        }
        val selectedTransformAsset = selectedTransformClip?.let { clip ->
            project.mediaAssets.firstOrNull { it.assetId == clip.mediaId }
        }
        if (selectedTransformClip != null) {
            val metadata = selectedTransformAsset?.metadata
            val sourceAspect = if (metadata != null && metadata.width > 0 && metadata.height > 0) {
                val pixelAspect = metadata.pixelAspectRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
                val rawAspect = metadata.width * pixelAspect / metadata.height
                if (metadata.rotationDegrees % 180 != 0) 1f / rawAspect else rawAspect
            } else aspectRatioFloat
            val isStill = selectedTransformAsset?.assetType == com.example.timeline.media.MediaAssetType.IMAGE ||
                selectedTransformAsset?.mimeType?.startsWith("image/") == true
            val shouldFitSourceBounds = isStill || selectedTransformClip.transform.fitMode ==
                com.example.timeline.core.transform.TransformFitMode.FIT || selectedTransformClip.transform.fitMode ==
                com.example.timeline.core.transform.TransformFitMode.ORIGINAL_SIZE
            val handleAspectRatio = if (shouldFitSourceBounds) sourceAspect else aspectRatioFloat
            TransformHandleOverlay(
                clip = selectedTransformClip,
                currentFrame = playheadFrame,
                timelineViewModel = timelineViewModel,
                onUpdateClipTransform = { clip, _, originalProject ->
                    timelineViewModel.commitClipTransformPreview(clip.id, originalProject)
                },
                onLiveTransformUpdate = { transform ->
                    timelineViewModel.updateClipTransformPreview(selectedTransformClip.id, transform)
                },
                modifier = Modifier.fillMaxSize(),
                projectWidth = project.settings.resolutionWidth,
                projectHeight = project.settings.resolutionHeight,
                contentAspectRatio = handleAspectRatio
            )
        }

        if (showSafeArea) {
            SafeAreaOverlay()
        }

        if (showGuideOverlay) {
            CanvasGuideOverlay()
        }
    }
}
