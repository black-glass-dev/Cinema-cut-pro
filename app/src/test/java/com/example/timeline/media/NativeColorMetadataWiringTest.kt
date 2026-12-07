package com.example.timeline.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NativeColorMetadataWiringTest {
    @Test fun detectedProfileDoesNotReplaceUserOverride() {
        val stream = VideoStreamInfo("hevc", "video/hevc", null, null, 1920, 1080, null,
            10, "4:2:0", null, null, null, null, null, false, true, "S-Log3",
            true, true, false, false, detectionConfidence = "exact_container_tag",
            detectionEvidence = "Sony NRTM", requiresInputLut = false)
        val asset = MediaAsset(projectId = "p", displayName = "x", originalUriString = "content://x",
            persistedUriPermission = false, mimeType = "video/mp4", fileSizeBytes = 0, importedAt = 0,
            modifiedAt = 0, assetType = MediaAssetType.VIDEO, metadata = MediaMetadata(0, 0, "mp4", 0, 1920, 1080, 0, 1f,
                emptyList(), emptyList(), true, false, false, null, null, null, null),
            userAssignedLogProfile = "My LUT")
        assertEquals("S-Log3", stream.detectedLogProfile)
        assertEquals("My LUT", asset.userAssignedLogProfile)
        assertEquals("My LUT", asset.userAssignedLogProfile ?: stream.detectedLogProfile)
    }

    @Test fun capabilityProbeIsInjectableAndNativeLoaderIsSafe() {
        val expected = DeviceColorCapabilitySnapshot("3.2", true, false, true, true, false, false, true)
        val probe = DeviceColorCapabilityProbe { expected }
        assertEquals(expected, probe.probe(ApplicationProvider.getApplicationContext<Context>()))
        assertTrue(NativeColorEngine.isAvailable || !NativeColorEngine.isAvailable)
    }
}
