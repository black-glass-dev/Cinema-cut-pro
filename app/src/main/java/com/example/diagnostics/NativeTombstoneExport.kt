package com.example.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Metadata-only pointer to an OS record; no trace bytes are read until the user confirms export. */
data class NativeTombstoneCandidate(
    val processName: String,
    val pid: Int,
    val timestampMs: Long,
    val reason: Int
) {
    fun displayTimeUtc(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS 'UTC'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(timestampMs))

    fun redactedSummary(): String = buildString {
        appendLine("Native process crash (ApplicationExitInfo reason code $reason)")
        appendLine("Process: $processName · PID $pid")
        appendLine("Exit time: ${displayTimeUtc()}")
        appendLine("Signal number / abort message: not parsed")
        appendLine("Crashing thread / modules / relative PCs / build IDs / stack: not parsed")
        append("Trace: Android reports a protobuf stream; raw stream not yet reviewed or parsed.")
    }
}

data class NativeTombstoneLookup(
    val supported: Boolean,
    val candidates: List<NativeTombstoneCandidate>,
    val message: String
)

data class NativeTombstoneSaveResult(
    val saved: Boolean,
    val message: String,
    val byteCount: Long = 0L,
    val sha256: String? = null
)

internal fun matchesNativeExportCrashReport(report: String, processName: String, pid: Int, timestampMs: Long): Boolean {
    if (!report.contains("Issue: Export process ended unexpectedly") ||
        !report.contains("Exit classification: native crash")
    ) return false
    val process = report.lineSequence().firstOrNull { it.startsWith("Exit process: ") }
        ?.removePrefix("Exit process: ")?.trim() ?: return false
    if (process != processName) return false
    val pidText = report.lineSequence().firstOrNull { it.startsWith("Exit PID: ") }
        ?.removePrefix("Exit PID: ")?.trim()
    if (pidText != null && pidText != "unknown" && pidText.toIntOrNull() != pid) return false
    val timeText = report.lineSequence().firstOrNull { it.startsWith("Exit time: ") }
        ?.removePrefix("Exit time: ")?.trim() ?: return false
    val reportTime = runCatching {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US)
            .apply { isLenient = false; timeZone = TimeZone.getTimeZone("UTC") }
            .parse(timeText)?.time
    }.getOrNull() ?: return false
    return timestampMs >= reportTime && timestampMs < reportTime + 1_000L
}

internal data class RawTraceCopySummary(val byteCount: Long, val sha256: String)
internal class RawTraceLimitExceeded : Exception()

/** Byte-for-byte bounded copy; deliberately performs no text or protobuf decoding. */
internal fun copyRawTraceBounded(input: InputStream, output: OutputStream, maxBytes: Long): RawTraceCopySummary {
    require(maxBytes > 0L)
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    val buffer = ByteArray(32 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) {
            val single = input.read()
            if (single < 0) break
            total++
            if (total > maxBytes) throw RawTraceLimitExceeded()
            output.write(single)
            digest.update(single.toByte())
            continue
        }
        total += count
        if (total > maxBytes) throw RawTraceLimitExceeded()
        output.write(buffer, 0, count)
        digest.update(buffer, 0, count)
    }
    output.flush()
    return RawTraceCopySummary(total, digest.digest().joinToString("") { "%02x".format(it) })
}

/** Raw protobuf export is opt-in and bounded; never decodes bytes as text. */
internal object NativeTombstoneExport {
    private const val MAX_TRACE_BYTES = 16L * 1024L * 1024L
    suspend fun findCorrelated(context: Context): NativeTombstoneLookup = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 31) {
            return@withContext NativeTombstoneLookup(false, emptyList(), "Raw native tombstone retrieval requires Android 12 / API 31 or newer.")
        }
        val reports = (CrashDiagnostics.getRecentReports(context) + CrashDiagnostics.getReport(context)).distinct()
        if (reports.none(::isNativeExportReport)) {
            return@withContext NativeTombstoneLookup(true, emptyList(), "No saved export-native-crash report is available to correlate. Existing diagnostics were not changed.")
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@withContext NativeTombstoneLookup(true, emptyList(), "Android did not provide process-exit history. The trace is unavailable through this app.")
        val exits = runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, 32) }
            .getOrElse { return@withContext NativeTombstoneLookup(true, emptyList(), "Android process-exit history could not be read: ${it.javaClass.simpleName}.") }
        val candidates = exits.asSequence()
            .filter { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
            .filter { info -> reports.any { report -> matchesNativeExportCrashReport(report, info.processName, info.pid, info.timestamp) } }
            .map { NativeTombstoneCandidate(it.processName, it.pid, it.timestamp, it.reason) }
            .distinctBy { Triple(it.processName, it.pid, it.timestampMs) }
            .sortedByDescending { it.timestampMs }
            .toList()
        val message = if (candidates.isEmpty()) {
            "No matching native-crash record is currently retained by Android. The old trace may have been aged out, cleared, or unavailable after update/reboot. Do not reproduce yet if you have not checked the report history."
        } else {
            "Android still lists ${candidates.size} correlated native-crash record(s). The stream may nevertheless be unavailable when requested. Nothing has been copied or shared."
        }
        NativeTombstoneLookup(true, candidates, message)
    }

    suspend fun saveRaw(context: Context, candidate: NativeTombstoneCandidate, destination: Uri): NativeTombstoneSaveResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 31) {
            return@withContext NativeTombstoneSaveResult(false, "Raw tombstone retrieval requires Android 12 / API 31 or newer.")
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@withContext NativeTombstoneSaveResult(false, "Android process-exit history is unavailable.")
        val info = runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, 32) }
            .getOrElse { return@withContext NativeTombstoneSaveResult(false, "Could not query Android process-exit history: ${it.javaClass.simpleName}.") }
            .firstOrNull {
                it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE && it.pid == candidate.pid &&
                    it.processName == candidate.processName && it.timestamp == candidate.timestampMs
            } ?: return@withContext NativeTombstoneSaveResult(false, "That exact OS record is no longer available. No output was written.")
        val input = runCatching { info.traceInputStream }
            .getOrElse { return@withContext NativeTombstoneSaveResult(false, "Android could not open this tombstone trace: ${it.javaClass.simpleName}.") }
            ?: return@withContext NativeTombstoneSaveResult(false, "The native-crash record remains, but its tombstone stream is unavailable.")

        try {
            var copied: RawTraceCopySummary? = null
            input.use { source ->
                val output = context.contentResolver.openOutputStream(destination, "w")
                if (output == null) {
                    deleteCreatedDocument(context, destination)
                    return@withContext NativeTombstoneSaveResult(false, "The selected document provider did not open the destination.")
                }
                output.use { sink -> copied = copyRawTraceBounded(source, sink, MAX_TRACE_BYTES) }
            }
            val summary = copied ?: return@withContext NativeTombstoneSaveResult(false, "The native trace was unavailable; no file was kept.")
            if (summary.byteCount == 0L) {
                deleteCreatedDocument(context, destination)
                return@withContext NativeTombstoneSaveResult(false, "Android returned an empty trace; it was not kept.")
            }
            NativeTombstoneSaveResult(
                true,
                "Raw tombstone protobuf saved. It was not parsed or validated; malformed status is unknown. Do not open it as text. No upload or sharing occurred.",
                summary.byteCount,
                summary.sha256
            )
        } catch (_: RawTraceLimitExceeded) {
            deleteCreatedDocument(context, destination)
            NativeTombstoneSaveResult(false, "Trace exceeded the 16 MiB safety limit; the partial document was removed where the provider allowed it.")
        } catch (failure: Exception) {
            deleteCreatedDocument(context, destination)
            NativeTombstoneSaveResult(false, "Trace could not be saved (${failure.javaClass.simpleName}); any partial document was removed where possible.")
        }
    }

    private fun isNativeExportReport(report: String): Boolean =
        report.contains("Issue: Export process ended unexpectedly") &&
            report.contains("Exit classification: native crash")

    private fun deleteCreatedDocument(context: Context, uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            .recoverCatching { context.contentResolver.delete(uri, null, null) }
    }

}
