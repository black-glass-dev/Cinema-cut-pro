package com.example.timeline.engine.preview

import android.content.Context
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.PlaybackVideoGraphWrapper
import androidx.media3.exoplayer.video.VideoFrameReleaseControl
import androidx.media3.exoplayer.video.VideoRendererEventListener
import java.util.ArrayList

/** Media3's ExoPlayer video-effects pipeline needs a replayable cache for paused-frame redraws. */
internal object Media3PreviewVideoGraphPolicy {
    const val ENABLE_REPLAYABLE_CACHE = true
}

/**
 * Default renderers with a video renderer that enables Media3's replayable frame cache.
 *
 * ExoPlayer's stock renderer disables this cache. Its video-graph redraw operation then throws
 * `Replaying when enableReplayableCache is set to false`, which can leave the preview black after
 * a paused-frame refresh or a surface/effect-graph transition.
 */
@UnstableApi
internal class ReplayableCacheRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>
    ) {
        val firstVideoRendererIndex = out.size
        super.buildVideoRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out
        )

        // Keep DefaultRenderersFactory's extension ordering and configuration. Replace only its
        // primary platform decoder renderer, preserving the same codec adapter and decoder options.
        check(out.getOrNull(firstVideoRendererIndex) is MediaCodecVideoRenderer) {
            "DefaultRenderersFactory did not create its primary MediaCodec video renderer"
        }
        out[firstVideoRendererIndex] = ReplayableCacheMediaCodecVideoRenderer(
            MediaCodecVideoRenderer.Builder(context)
                .setCodecAdapterFactory(getCodecAdapterFactory())
                .setMediaCodecSelector(mediaCodecSelector)
                .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs)
                .setEnableDecoderFallback(enableDecoderFallback)
                .setEventHandler(eventHandler)
                .setEventListener(eventListener)
                .setMaxDroppedFramesToNotify(DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
                .experimentalSetParseAv1SampleDependencies(true)
                .experimentalSetLateThresholdToDropDecoderInputUs(
                    MediaCodecVideoRenderer.DEFAULT_LATE_THRESHOLD_TO_DROP_DECODER_INPUT_US
                )
                .setEnableDurationToProgressUs(false)
                .setEarlySchedulingThresholdUs(
                    MediaCodecVideoRenderer.DEFAULT_EARLY_SCHEDULING_THRESHOLD_US
                )
        )
    }
}

@UnstableApi
private class ReplayableCacheMediaCodecVideoRenderer(
    builder: MediaCodecVideoRenderer.Builder
) : MediaCodecVideoRenderer(builder) {
    override fun createPlaybackVideoGraphWrapper(
        context: Context,
        videoFrameReleaseControl: VideoFrameReleaseControl
    ): PlaybackVideoGraphWrapper = PlaybackVideoGraphWrapper.Builder(context, videoFrameReleaseControl)
        .setEnablePlaylistMode(true)
        .setEnableReplayableCache(Media3PreviewVideoGraphPolicy.ENABLE_REPLAYABLE_CACHE)
        .setClock(getClock())
        .build()
}
