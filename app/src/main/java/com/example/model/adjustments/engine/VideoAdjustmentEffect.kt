package com.example.model.adjustments.engine

import android.content.Context
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.example.model.adjustments.VideoAdjustmentParams
import java.util.concurrent.atomic.AtomicReference

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VideoAdjustmentEffect(
    currentParams: VideoAdjustmentParams = VideoAdjustmentParams.default(),
    private val frameParamsProvider: ((presentationTimeUs: Long) -> VideoAdjustmentParams)? = null,
    private val previewFailureFallback: Boolean = false
) : GlEffect {
    private val paramsSnapshot = AtomicReference(currentParams)

    /** Publish a complete immutable grade snapshot to the Media3 GL thread. */
    var currentParams: VideoAdjustmentParams
        get() = paramsSnapshot.get()
        set(value) { paramsSnapshot.set(value) }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        AdjustmentShaderProgram(
            context = context,
            useHdr = useHdr,
            provider = { paramsSnapshot.get() },
            frameParamsProvider = frameParamsProvider,
            previewFailureFallback = previewFailureFallback
        )
}
