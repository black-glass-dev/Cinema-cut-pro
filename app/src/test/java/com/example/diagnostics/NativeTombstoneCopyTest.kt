package com.example.diagnostics

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeTombstoneCopyTest {
    @Test
    fun preservesBinaryBytesExactlyAndReturnsDigest() {
        val bytes = byteArrayOf(0, 0x50, 0x42, 0xff.toByte(), 0x00, 0x0a)
        val output = ByteArrayOutputStream()
        val result = copyRawTraceBounded(ByteArrayInputStream(bytes), output, maxBytes = bytes.size.toLong())
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(bytes.size.toLong(), result.byteCount)
        assertEquals(64, result.sha256.length)
    }

    @Test
    fun rejectsOversizedTraceInsteadOfWritingPastTheBound() {
        val output = ByteArrayOutputStream()
        assertThrows(RawTraceLimitExceeded::class.java) {
            copyRawTraceBounded(ByteArrayInputStream(byteArrayOf(1, 2, 3)), output, maxBytes = 2)
        }
        assertEquals(0, output.size())
    }
}
