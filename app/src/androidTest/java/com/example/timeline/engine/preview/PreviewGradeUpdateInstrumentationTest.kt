package com.example.timeline.engine.preview

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.model.adjustments.VideoAdjustmentParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

/** Android-side invariant test: ordinary grade snapshots must not replace the player or seek. */
@RunWith(AndroidJUnit4::class)
class PreviewGradeUpdateInstrumentationTest {
    @Test fun repeatedGradeSnapshotsKeepMedia3PlayerAndDoNotPrepareOrSeek() = runBlocking {
        val engine = withContext(Dispatchers.Main) {
            Media3FallbackPreviewEngine(ApplicationProvider.getApplicationContext())
        }
        try {
            withContext(Dispatchers.Main) {
                val player = engine.exoPlayer
                repeat(40) { index ->
                    val exposure = if (index % 2 == 0) 1.25f else -0.75f
                    engine.updatePreviewGrade(VideoAdjustmentParams.default().copy(exposureStops = exposure))
                    assertSame("grade update replaced ExoPlayer", player, engine.exoPlayer)
                }
                val metrics = engine.playbackMetrics.value
                assertEquals(40L, metrics.gradeParameterUpdates)
                assertEquals(0L, metrics.previewSeeks)
                assertEquals(0L, metrics.previewPrepares)
                assertEquals(0L, metrics.effectGraphInstalls)
            }
        } finally {
            withContext(Dispatchers.Main) { engine.release() }
        }
    }
}
