package com.example.timeline.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxySettingsTest {
    @Test
    fun onlyDetectedHdrInputsAreToneMappedToSdr() {
        assertFalse(ProxySettings(sourceIsHdr = false, forceSdr = true).shouldToneMapHdrToSdr)
        assertTrue(ProxySettings(sourceIsHdr = true, forceSdr = true).shouldToneMapHdrToSdr)
        assertFalse(ProxySettings(sourceIsHdr = true, forceSdr = false).shouldToneMapHdrToSdr)
    }

    @Test
    fun selectedPreviewResolutionCreatesCorrectLandscapeAndPortraitProxySizes() {
        assertEquals(640 to 360, proxyDimensionsFor(3840, 2160, 640))
        assertEquals(960 to 540, proxyDimensionsFor(3840, 2160, 960))
        assertEquals(1280 to 720, proxyDimensionsFor(3840, 2160, 1280))
        assertEquals(360 to 640, proxyDimensionsFor(2160, 3840, 640))
        assertEquals(640 to 360, proxyDimensionsFor(640, 360, 1280))
    }
}
