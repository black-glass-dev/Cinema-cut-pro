package com.example.timeline.engine.preview

import androidx.test.core.app.ApplicationProvider
import androidx.media3.exoplayer.DefaultRenderersFactory
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReplayableCacheRenderersFactoryTest {
    @Test
    fun usesThePublicMedia3RendererFactoryInsteadOfRestrictedBuilders() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            DefaultRenderersFactory::class.java,
            createMedia3PreviewRenderersFactory(context)::class.java
        )
    }
}
