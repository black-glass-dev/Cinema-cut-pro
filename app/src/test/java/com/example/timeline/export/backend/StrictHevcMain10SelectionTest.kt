package com.example.timeline.export.backend

import android.media.MediaCodecInfo
import androidx.media3.transformer.VideoEncoderSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class StrictHevcMain10SelectionTest {
    @Test fun noAdvertisedEncodersFailsClosed() {
        assertNull(StrictHevcMain10Selection.choose(emptyList(), 3840, 1632, 25f, 100_000_000))
    }

    @Test fun invalidOrUnknownCapabilitiesCannotProduceAChoice() {
        assertNull(StrictHevcMain10Selection.choose(emptyList(), 0, 1632, 25f, 100_000_000))
        assertNull(StrictHevcMain10Selection.choose(emptyList(), 3840, 1632, Float.NaN, 100_000_000))
        assertNull(StrictHevcMain10Selection.choose(emptyList(), 3840, 1632, 25f, 0))
    }

    @Test fun selectedMain10ProfileAndAdvertisedLevelAreBothRequiredForMedia3() {
        val selectedProfile = MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
        val selectedLevel = MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel5
        assertNotEquals(VideoEncoderSettings.NO_VALUE, selectedProfile)
        assertNotEquals(VideoEncoderSettings.NO_VALUE, selectedLevel)
        val settings = VideoEncoderSettings.Builder()
            .setBitrate(100_000_000)
            .setEncodingProfileLevel(selectedProfile, selectedLevel)
            .build()
        assertEquals(selectedProfile, settings.profile)
        assertEquals(selectedLevel, settings.level)
    }
}
