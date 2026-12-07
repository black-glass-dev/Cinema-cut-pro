package com.example.timeline.engine.preview

import android.content.Context
import androidx.media3.exoplayer.DefaultRenderersFactory

/** Uses only Media3's public renderer-factory API; paused-frame behavior remains device-tested. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun createMedia3PreviewRenderersFactory(context: Context): DefaultRenderersFactory =
    DefaultRenderersFactory(context)
