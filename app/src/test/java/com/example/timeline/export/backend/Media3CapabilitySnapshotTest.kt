package com.example.timeline.export.backend

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.timeline.media.DeviceColorCapabilityProbe
import com.example.timeline.media.DeviceColorCapabilitySnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Media3CapabilitySnapshotTest {
    @Test
    fun backendReusesOneDeviceCapabilitySnapshotDuringSelectionAndValidation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var probeCalls = 0
        val probe = DeviceColorCapabilityProbe {
            probeCalls++
            DeviceColorCapabilitySnapshot(
                glesVersion = "3.2",
                colorBufferFloat = false,
                textureFloatLinear = false,
                displayHdr = false,
                hevcMain10 = false,
                hevcMain10Hdr10 = false,
                abgr2101010 = false,
                hdrEditing = false
            )
        }
        val backend = Media3TransformerBackend(context, colorCapabilityProbe = probe)
        backend.getCapabilities()
        backend.getCapabilities()
        assertEquals(1, probeCalls)
    }
}
