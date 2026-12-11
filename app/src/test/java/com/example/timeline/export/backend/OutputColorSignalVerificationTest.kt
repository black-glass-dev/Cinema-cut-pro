package com.example.timeline.export.backend

import android.media.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputColorSignalVerificationTest {
    @Test fun syntheticAvcRec709PassesWhenExactFfmpegCicpAndAndroidObservationAgree() {
        // Synthetic verifier vector only. The historical #274 observed CICP values were not
        // captured, so this test does not claim to reproduce or explain that device failure.
        // MediaFormat reports generic SDR transfer; FFmpeg codec parameters supply exact CICP.
        val transfer = verifyColorSignal(
            "transfer", expectedCicp = 1, ffmpegCodecParameterCicp = 1,
            androidRawValue = MediaFormat.COLOR_TRANSFER_SDR_VIDEO,
            androidCicp = androidColorTransferToCicp(MediaFormat.COLOR_TRANSFER_SDR_VIDEO),
            androidMeaning = androidColorTransferName(MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        )
        val primaries = verifyColorSignal(
            "primaries", expectedCicp = 1, ffmpegCodecParameterCicp = 1,
            androidRawValue = MediaFormat.COLOR_STANDARD_BT709,
            androidCicp = androidColorStandardToCicp(MediaFormat.COLOR_STANDARD_BT709),
            androidMeaning = androidColorStandardName(MediaFormat.COLOR_STANDARD_BT709)
        )
        assertEquals(ColorSignalVerdict.MATCH, transfer.verdict)
        assertEquals(ColorSignalVerdict.MATCH, primaries.verdict)
    }

    @Test fun wrongExactCicpIsMismatchAndDiagnosticsIdentifyRequestAndSources() {
        val result = verifyColorSignal(
            "primaries", 1, 9, 0,
            androidColorStandardToCicp(0),
            androidColorStandardName(0)
        )
        assertEquals(ColorSignalVerdict.MISMATCH, result.verdict)
        assertTrue(result.diagnostic, result.diagnostic.contains("requested CICP=1"))
        assertTrue(result.diagnostic, result.diagnostic.contains("FFmpeg codec-parameter CICP=9"))
        assertTrue(result.diagnostic, result.diagnostic.contains("Android raw=0 (unspecified)"))
        assertTrue(colorSignalFailure(result).contains("signal disagrees"))
    }

    @Test fun absentAndUnspecifiedAreUnknownNotExplicitMismatch() {
        val absent = verifyColorSignal("primaries", 1, null, null, null, "absent")
        val unspecified = verifyColorSignal("primaries", 1, 0, 0, null, "unspecified")
        assertEquals(ColorSignalVerdict.UNKNOWN, absent.verdict)
        assertEquals(ColorSignalVerdict.UNKNOWN, unspecified.verdict)
        assertTrue(absent.diagnostic.contains("FFmpeg codec-parameter CICP=absent"))
        assertTrue(unspecified.diagnostic.contains("Android raw=0 (unspecified)"))
    }

    @Test fun contradictoryExactSourcesAreNeverAccepted() {
        val result = verifyColorSignal("primaries", 1, 1, MediaFormat.COLOR_STANDARD_BT2020,
            androidColorStandardToCicp(MediaFormat.COLOR_STANDARD_BT2020),
            androidColorStandardName(MediaFormat.COLOR_STANDARD_BT2020))
        assertEquals(ColorSignalVerdict.CONFLICT, result.verdict)
        assertTrue(colorSignalFailure(result).contains("contradict each other"))
    }

    @Test fun matrixAndRangeCanBeVerifiedWithoutInventingAndroidMatrixEvidence() {
        assertEquals(1, ffmpegRangeToVerification(1))
        assertEquals(2, ffmpegRangeToVerification(2))
        assertTrue(ffmpegRangeToVerification(0) == null)
        assertEquals(1, androidColorRangeToVerification(MediaFormat.COLOR_RANGE_LIMITED))
        assertEquals(2, androidColorRangeToVerification(MediaFormat.COLOR_RANGE_FULL))
        assertEquals(ColorSignalVerdict.MATCH, verifyColorSignal("matrix", 1, 1, null, null, "not exposed").verdict)
        assertEquals(ColorSignalVerdict.UNKNOWN, verifyColorSignal("matrix", 1, null, null, null, "not exposed").verdict)
    }

    @Test fun androidSdrTransferIsNotMisrepresentedAsExactBt709Cicp() {
        assertTrue(androidColorTransferToCicp(MediaFormat.COLOR_TRANSFER_SDR_VIDEO) == null)
        assertEquals(18, androidColorTransferToCicp(MediaFormat.COLOR_TRANSFER_HLG))
        assertEquals(16, androidColorTransferToCicp(MediaFormat.COLOR_TRANSFER_ST2084))
        assertEquals(1, androidColorStandardToCicp(MediaFormat.COLOR_STANDARD_BT709))
        assertEquals(9, androidColorStandardToCicp(MediaFormat.COLOR_STANDARD_BT2020))
    }
}
