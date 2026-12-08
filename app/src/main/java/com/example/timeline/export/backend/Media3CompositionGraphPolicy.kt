package com.example.timeline.export.backend

import androidx.media3.common.C
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItemSequence

/** Media3 1.11.1 selects MultipleInputVideoGraph only when >1 sequence registers video tracks. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object Media3CompositionGraphPolicy {
    fun videoSequenceCount(sequences: List<EditedMediaItemSequence>): Int =
        sequences.count { C.TRACK_TYPE_VIDEO in it.trackTypes }

    fun canRepresentSingleInputTransforms(
        sequences: List<EditedMediaItemSequence>,
        transforms: List<com.example.timeline.core.transform.ClipTransform>
    ): Boolean = videoSequenceCount(sequences) > 1 || transforms.all { it == com.example.timeline.core.transform.ClipTransform.defaultTransform() }

    fun buildComposition(
        sequences: List<EditedMediaItemSequence>,
        hdrMode: Int,
        compositorSettings: VideoCompositorSettings
    ): Composition {
        val builder = Composition.Builder(sequences).setHdrMode(hdrMode)
        if (videoSequenceCount(sequences) > 1) {
            builder.setVideoCompositorSettings(compositorSettings)
        }
        return builder.build()
    }
}
