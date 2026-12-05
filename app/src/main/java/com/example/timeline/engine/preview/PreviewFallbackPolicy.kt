package com.example.timeline.engine.preview

/**
 * The replayable-cache failure is in Media3's video-effects graph, not the source file. Media3
 * cannot reliably remove that graph in-place, so the viewport must leave the engine instance and
 * try a separate decoder rather than calling setVideoEffects(emptyList()).
 */
internal fun shouldFallbackFromMedia3EffectFailure(
    engineType: PreviewEngineType,
    failure: PreviewPlaybackFailure?,
    autoFallbackEnabled: Boolean,
    fallbackAlreadyAttempted: Boolean
): Boolean = autoFallbackEnabled &&
    !fallbackAlreadyAttempted &&
    engineType == PreviewEngineType.MEDIA3_FALLBACK &&
    failure?.isVideoEffectFailure == true
