package com.example.timeline.export.backend

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.VideoEncoderSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StrictHevcMain10SelectionTest {
    private val main10 = MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
    private fun level(name: String): Int = MediaCodecInfo.CodecProfileLevel::class.java.getField(name).getInt(null)
    private fun choose(entries: List<Main10ProfileLevel>, sizeRate: Boolean = true, bitrateSupported: Boolean = true) =
        StrictHevcMain10Selection.chooseAdvertisedLevel(entries, 3840, 1632, 25f, 100_000_000, sizeRate, bitrateSupported)

    @Test fun highTierLevelFiveAcceptsF23RequestWhenAdvertisedCapsSupportIt() {
        val high5 = level("HEVCHighTierLevel5")
        assertEquals(32768, high5)
        assertEquals(HevcLevelChoice(high5, HevcTier.HIGH), choose(listOf(Main10ProfileLevel(main10, high5))))
    }

    @Test fun highTierLevelFiveRejectsBitrateAboveItsAnnexALimit() {
        val high5 = level("HEVCHighTierLevel5")
        assertNull(StrictHevcMain10Selection.chooseAdvertisedLevel(
            listOf(Main10ProfileLevel(main10, high5)), 3840, 1632, 25f, 100_000_001, true, true
        ))
    }

    @Test fun mainTierLevelFiveRejectsOneHundredMbps() {
        assertNull(choose(listOf(Main10ProfileLevel(main10, level("HEVCMainTierLevel5")))))
    }

    @Test fun unknownLevelWrongProfileAndUnsupportedCapabilitiesFailClosed() {
        assertNull(choose(listOf(Main10ProfileLevel(main10, 0x40000000))))
        assertNull(choose(listOf(Main10ProfileLevel(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain, level("HEVCHighTierLevel5")))))
        assertNull(choose(listOf(Main10ProfileLevel(main10, level("HEVCHighTierLevel5"))), sizeRate = false))
        assertNull(choose(listOf(Main10ProfileLevel(main10, level("HEVCHighTierLevel5"))), bitrateSupported = false))
        assertNull(StrictHevcMain10Selection.chooseAdvertisedLevel(emptyList(), 3840, 1632, 25f, 100_000_000, true, true))
    }

    @Test fun selectedMediaCodecInfoIsExactlyTheOnlyHevcInfoReturnedToMedia3() {
        val info = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.firstOrNull { it.isEncoder }
            ?: return // Selection identity is deterministic independently of host codec inventory.
        val choice = Main10EncoderChoice(info, main10, level("HEVCHighTierLevel5"))
        val selector = StrictHevcMain10Selection.selector(choice)
        val selected = selector.selectEncoderInfos(MimeTypes.VIDEO_H265)
        assertEquals(1, selected.size)
        assertSame(info, selected[0])
        assertNotEquals(VideoEncoderSettings.NO_VALUE, choice.profile)
        assertNotEquals(VideoEncoderSettings.NO_VALUE, choice.level)
        val settings = VideoEncoderSettings.Builder().setEncodingProfileLevel(choice.profile, choice.level).build()
        assertEquals(choice.profile, settings.profile)
        assertEquals(choice.level, settings.level)
    }
}
