package com.example.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashDiagnosticsThrowableTest {
    @Test
    fun capturesCauseAndStackWhileRedactingDevicePaths() {
        val root = IllegalStateException("asset failed at /data/user/0/private/source.mp4", IOExceptionLike("decoder root cause"))
        val report = CrashDiagnostics.describeThrowable(root)
        assertTrue(report.contains("IllegalStateException"))
        assertTrue(report.contains("decoder root cause"))
        assertTrue(report.contains("CrashDiagnosticsThrowableTest"))
        assertTrue(report.contains("[device-path]"))
        assertFalse(report.contains("/data/user/0/private/source.mp4"))
    }

    @Test
    fun boundsThrowableOutput() {
        val report = CrashDiagnostics.describeThrowable(IllegalStateException("x".repeat(40_000)), 512)
        assertTrue(report.length <= 512)
    }

    private class IOExceptionLike(message: String) : RuntimeException(message)
}
