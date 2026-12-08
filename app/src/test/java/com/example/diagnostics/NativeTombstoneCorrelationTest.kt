package com.example.diagnostics

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeTombstoneCorrelationTest {
    private val exitAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.parse("2026-12-08 10:42:24 UTC")!!.time

    private val report = """Cinema Cut Pro diagnostic report
Issue: Export process ended unexpectedly
Exit classification: native crash
Exit process: com.aistudio.chromapro.xzvqpw
Exit PID: 8172
Exit time: 2026-12-08 10:42:24 UTC
"""

    @Test
    fun correlatesExactProcessPidAndRenderedOneSecondWindow() {
        assertTrue(matchesNativeExportCrashReport(report, "com.aistudio.chromapro.xzvqpw", 8172, exitAt))
        assertTrue(matchesNativeExportCrashReport(report, "com.aistudio.chromapro.xzvqpw", 8172, exitAt + 999))
        assertFalse(matchesNativeExportCrashReport(report, "com.other.process", 8172, exitAt))
        assertFalse(matchesNativeExportCrashReport(report, "com.aistudio.chromapro.xzvqpw", 22, exitAt))
        assertFalse(matchesNativeExportCrashReport(report, "com.aistudio.chromapro.xzvqpw", 8172, exitAt + 1_000))
    }

    @Test
    fun correlatesLegacyPhase4aReportWithoutPidWithinTimestampWindow() {
        val legacyReport = report.lineSequence().filterNot { it.startsWith("Exit PID:") }.joinToString("\n")
        assertTrue(matchesNativeExportCrashReport(legacyReport, "com.aistudio.chromapro.xzvqpw", 1, exitAt))
    }

    @Test
    fun ignoresOtherExitTypesAndNonExportReports() {
        assertFalse(matchesNativeExportCrashReport(report.replace("native crash", "ANR"), "com.aistudio.chromapro.xzvqpw", 8172, exitAt))
        assertFalse(matchesNativeExportCrashReport(report.replace("Export process ended unexpectedly", "App stopped"), "com.aistudio.chromapro.xzvqpw", 8172, exitAt))
    }
}
