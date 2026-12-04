package com.example.timeline.engine.preview

import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayableCacheRenderersFactoryTest {
    @Test
    fun media3PreviewEnablesReplayableFrameCacheForRedraw() {
        assertTrue(Media3PreviewVideoGraphPolicy.ENABLE_REPLAYABLE_CACHE)
    }
}
