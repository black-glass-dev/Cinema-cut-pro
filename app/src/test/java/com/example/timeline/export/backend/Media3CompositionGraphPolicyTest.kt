package com.example.timeline.export.backend

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Media3CompositionGraphPolicyTest {
    private val canvas = Size(1920, 1080)
    private val custom = object : VideoCompositorSettings {
        override fun getOutputSize(inputSizes: List<Size>) = canvas
        override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings =
            StaticOverlaySettings.Builder().setAlphaScale(if (inputId == 0) 0.75f else 1f).build()
    }

    @Test
    fun oneVideoSequenceUsesMedia3DefaultCompositorSettings() {
        val sequence = sequence(C.TRACK_TYPE_VIDEO, "video-one")
        val composition = build(listOf(sequence))
        assertSame(VideoCompositorSettings.DEFAULT, composition.videoCompositorSettings)
        assertEquals(1, Media3CompositionGraphPolicy.videoSequenceCount(composition.sequences))
    }

    @Test
    fun audioOnlySequenceDoesNotTriggerMultipleVideoGraph() {
        val video = sequence(C.TRACK_TYPE_VIDEO, "video")
        val audio = sequence(C.TRACK_TYPE_AUDIO, "audio")
        val composition = build(listOf(audio, video))
        assertEquals(1, Media3CompositionGraphPolicy.videoSequenceCount(composition.sequences))
        assertSame(VideoCompositorSettings.DEFAULT, composition.videoCompositorSettings)
    }

    @Test
    fun singleInputTransformIsExplicitlyRejectedButDefaultTransformPasses() {
        val video = sequence(C.TRACK_TYPE_VIDEO, "video")
        val identity = com.example.timeline.core.transform.ClipTransform.defaultTransform()
        val opacityTransform = identity.copy(transformParams = identity.transformParams.copy(opacity = 0.5f))
        assertTrue(Media3CompositionGraphPolicy.canRepresentSingleInputTransforms(listOf(video), listOf(identity)))
        assertFalse(Media3CompositionGraphPolicy.canRepresentSingleInputTransforms(listOf(video), listOf(opacityTransform)))
        assertTrue(Media3CompositionGraphPolicy.canRepresentSingleInputTransforms(listOf(video, sequence(C.TRACK_TYPE_VIDEO, "upper")), listOf(opacityTransform)))
    }

    @Test
    fun twoVideoSequencesKeepMultiInputSettingsAndForegroundOrdering() {
        // Both real Media3 sequences have equal, overlapping two-second inputs.
        val background = sequence(C.TRACK_TYPE_VIDEO, "background")
        val foreground = sequence(C.TRACK_TYPE_VIDEO, "foreground")
        val composition = build(listOf(foreground, background))
        assertEquals(2, Media3CompositionGraphPolicy.videoSequenceCount(composition.sequences))
        assertSame(custom, composition.videoCompositorSettings)
        assertEquals("foreground", composition.sequences.first().editedMediaItems.first().mediaItem.mediaId)
        assertEquals("background", composition.sequences.last().editedMediaItems.first().mediaItem.mediaId)
        assertEquals(canvas, composition.videoCompositorSettings.getOutputSize(emptyList()))
        assertEquals(0.75f, composition.videoCompositorSettings.getOverlaySettings(0, 0).alphaScale)
    }

    @Test
    fun sequentialItemsGapsCanvasAndGradeEffectsRemainOnRealCompositionItems() {
        val grade = createMedia3ClipAdjustmentEffect(
            com.example.model.adjustments.VideoAdjustmentParams.default(),
            null
        )
        val canvasPresentation = Presentation.createForWidthAndHeight(1920, 1080, Presentation.LAYOUT_SCALE_TO_FIT)
        val first = EditedMediaItem.Builder(MediaItem.Builder().setMediaId("first").setUri("file:///first.mp4").build())
            .setEffects(Effects(emptyList(), listOf(canvasPresentation, grade)))
            .build()
        val second = item("second")
        val sequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO))
            .addItem(first)
            .addGap(1_000_000)
            .addItem(second)
            .build()
        val composition = build(listOf(sequence))
        val resultingItems = composition.sequences.single().editedMediaItems
        assertEquals(3, resultingItems.size)
        assertEquals(1_000_000L, resultingItems[1].durationUs)
        assertEquals(2, resultingItems.first().effects.videoEffects.size)
        assertSame(canvasPresentation, resultingItems.first().effects.videoEffects.first())
        assertSame(grade, resultingItems.first().effects.videoEffects.last())
        assertSame(VideoCompositorSettings.DEFAULT, composition.videoCompositorSettings)
    }

    private fun build(sequences: List<EditedMediaItemSequence>) =
        Media3CompositionGraphPolicy.buildComposition(sequences, Composition.HDR_MODE_KEEP_HDR, custom)

    private fun sequence(trackType: Int, id: String) =
        EditedMediaItemSequence.Builder(setOf(trackType)).addItem(item(id)).build()

    private fun item(id: String) = EditedMediaItem.Builder(
        MediaItem.Builder().setMediaId(id).setUri("file:///$id.mp4").build()
    ).setDurationUs(2_000_000).build()
}
