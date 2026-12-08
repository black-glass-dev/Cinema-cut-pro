package com.example.timeline.engine.preview

/** Best-effort stage labels from available stack/cause data; unknown remains explicit. */
internal fun inferPlaybackFailureStage(
    causeChain: String,
    stackTrace: String,
    operation: String,
    playbackEnded: Boolean,
    buffering: Boolean
): String {
    val text = "$causeChain\n$stackTrace".lowercase()
    return when {
        text.contains("detaching surface timed out") || text.contains("setvideooutputinternal") ||
            text.contains("onsurfacetexturedestroyed") -> "surface detach / output handoff"
        text.contains("seek") -> "seek"
        text.contains("videoframeprocessing") || text.contains("shader") -> "effect initialization / frame processing"
        playbackEnded -> "end-of-stream"
        operation != "idle" -> operation
        buffering -> "source open / decode"
        else -> "unknown playback stage"
    }
}
