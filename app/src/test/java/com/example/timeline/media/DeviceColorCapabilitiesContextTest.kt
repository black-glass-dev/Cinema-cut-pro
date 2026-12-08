package com.example.timeline.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceColorCapabilitiesContextTest {
    @Test
    fun doesNotCallGlesExtensionQueryWithoutCurrentContext() {
        var called = false
        val result = readGlesExtensionsIfCurrentContext(contextCurrent = false) {
            called = true
            "GL_EXT_color_buffer_float"
        }
        assertNull(result)
        assertEquals(false, called)
    }

    @Test
    fun readsExtensionsOnlyWhenContextIsCurrent() {
        var called = false
        val result = readGlesExtensionsIfCurrentContext(contextCurrent = true) {
            called = true
            "GL_EXT_color_buffer_float"
        }
        assertEquals(true, called)
        assertEquals("GL_EXT_color_buffer_float", result)
    }
}
