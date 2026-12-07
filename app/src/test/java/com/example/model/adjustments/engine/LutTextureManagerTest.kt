package com.example.model.adjustments.engine

import android.opengl.GLES30
import org.junit.Assert.assertEquals
import org.junit.Test

class LutTextureManagerTest {
    @Test
    fun drainStopsWhenGlQueueIsEmpty() {
        var reads = 0
        val result = drainGlErrors({
            reads++
            if (reads == 1) 0x0500 else GLES30.GL_NO_ERROR
        })
        assertEquals(GLES30.GL_NO_ERROR, result)
        assertEquals(2, reads)
    }

    @Test
    fun drainIsBoundedWhenDriverNeverReportsEmptyQueue() {
        var reads = 0
        val result = drainGlErrors({ reads++; 0x0500 }, maxReads = 4)
        assertEquals(0x0500, result)
        assertEquals(4, reads)
    }
}
