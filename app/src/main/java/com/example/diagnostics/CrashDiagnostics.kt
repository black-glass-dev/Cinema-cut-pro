package com.example.diagnostics

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Persists the last Java crash and import-stage breadcrumb so a user can copy it after relaunch. */
object CrashDiagnostics {
    private const val PREFS_NAME = "crash_diagnostics"
    private const val KEY_REPORT = "last_report"
    private const val KEY_HISTORY = "recent_reports"
    private const val MAX_HISTORY_COUNT = 5
    private const val MAX_HISTORY_ITEM_LENGTH = 8_000
    private const val KEY_IMPORT_ACTIVE = "import_active"
    private const val KEY_IMPORT_STAGE = "import_stage"
    private const val KEY_LAST_STAGE = "last_import_stage"
    private const val KEY_EXPORT_ACTIVE = "export_active"
    private const val KEY_EXPORT_STARTED = "export_started_ms"
    private const val KEY_EXPORT_STAGE = "export_stage"
    private const val KEY_EXPORT_STAGE_AT = "export_stage_at_ms"
    private const val KEY_EXPORT_OUTPUT_NAME = "export_output_name"
    private const val KEY_EXPORT_PROCESS = "export_process"
    private const val KEY_EXPORT_PID = "export_pid"
    private const val MAX_REPORT_LENGTH = 48_000
    private const val MAX_EXPORT_STAGE_LENGTH = 80

    @Volatile private var initialized = false
    private val initializationLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(initializationLock) {
            if (initialized) return
            val appContext = context.applicationContext
            val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val importWasActive = preferences.getBoolean(KEY_IMPORT_ACTIVE, false)
            val priorReport = preferences.getString(KEY_REPORT, null)
            if (importWasActive && priorReport.isNullOrBlank()) {
                val stage = preferences.getString(KEY_IMPORT_STAGE, "unknown import stage") ?: "unknown import stage"
                saveReport(
                    appContext,
                    formatReport(
                        context = appContext,
                        title = "App stopped unexpectedly during media import",
                        detail = "The previous process ended before the import finished. Last recorded stage: $stage. " +
                            "This can indicate an Android/native crash; no Java stack trace was available."
                    )
                )
            }
            if (importWasActive) {
                preferences.edit().putBoolean(KEY_IMPORT_ACTIVE, false).commit()
            }

            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                val activeAtCrash = preferences.getBoolean(KEY_IMPORT_ACTIVE, false)
                val stageAtCrash = preferences.getString(KEY_IMPORT_STAGE, null)
                val title = if (activeAtCrash) {
                    "Uncaught exception during media import"
                } else {
                    "Uncaught app exception"
                }
                val details = buildString {
                    if (activeAtCrash) appendLine("Import stage: ${stageAtCrash ?: "unknown"}")
                    appendLine("Thread: ${thread.name}")
                    appendLine("Exception: ${error.javaClass.name}: ${error.message.orEmpty()}")
                    val stack = StringWriter().also { writer -> error.printStackTrace(PrintWriter(writer)) }.toString()
                    append(stack)
                }
                try {
                    saveReport(appContext, formatReport(appContext, title, details), synchronous = true)
                } catch (storeFailure: Throwable) {
                    Log.e("CrashDiagnostics", "Could not persist uncaught crash diagnostics", storeFailure)
                }
                try {
                    if (previousHandler != null) previousHandler.uncaughtException(thread, error)
                    else {
                        android.os.Process.killProcess(android.os.Process.myPid())
                        exitProcess(10)
                    }
                } catch (handlerFailure: Throwable) {
                    Log.e("CrashDiagnostics", "Previous uncaught-exception handler failed", handlerFailure)
                    android.os.Process.killProcess(android.os.Process.myPid())
                    exitProcess(10)
                }
            }
            initialized = true
        }
    }

    suspend fun refreshPendingExportExit(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = preferences(appContext)
        synchronized(initializationLock) { inspectPreviousExportExit(appContext, prefs) }
    }

    /** Durable export breadcrumbs use only coarse stage names and a staging basename, never project/media metadata. */
    fun beginExport(context: Context, outputFile: java.io.File, stage: String = "queued") {
        val prefs = preferences(context)
        prefs.edit()
            .putBoolean(KEY_EXPORT_ACTIVE, true)
            .putLong(KEY_EXPORT_STARTED, System.currentTimeMillis())
            .putString(KEY_EXPORT_STAGE, safeExportStage(stage))
            .putLong(KEY_EXPORT_STAGE_AT, System.currentTimeMillis())
            .putString(KEY_EXPORT_OUTPUT_NAME, outputFile.name.take(160))
            .putString(KEY_EXPORT_PROCESS, if (Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName() else context.packageName)
            .putInt(KEY_EXPORT_PID, android.os.Process.myPid())
            .commit()
    }

    fun updateExportStage(context: Context, stage: String) {
        preferences(context).edit()
            .putString(KEY_EXPORT_STAGE, safeExportStage(stage))
            .putLong(KEY_EXPORT_STAGE_AT, System.currentTimeMillis())
            .commit()
    }

    fun finishExport(context: Context, terminalStatus: String) {
        val status = safeExportStage(terminalStatus)
        preferences(context).edit()
            .putBoolean(KEY_EXPORT_ACTIVE, false)
            .putString(KEY_EXPORT_STAGE, "terminal:$status")
            .putLong(KEY_EXPORT_STAGE_AT, System.currentTimeMillis())
            .remove(KEY_EXPORT_STARTED)
            .remove(KEY_EXPORT_OUTPUT_NAME)
            .remove(KEY_EXPORT_PROCESS)
            .remove(KEY_EXPORT_PID)
            .commit()
    }

    private fun safeExportStage(stage: String): String =
        stage.replace(Regex("[^A-Za-z0-9 _:/.-]"), "_").take(MAX_EXPORT_STAGE_LENGTH).ifBlank { "unknown" }

    @android.annotation.TargetApi(30)
    private fun inspectPreviousExportExit(context: Context, prefs: SharedPreferences) {
        if (!prefs.getBoolean(KEY_EXPORT_ACTIVE, false)) return
        val started = prefs.getLong(KEY_EXPORT_STARTED, 0L)
        val stage = prefs.getString(KEY_EXPORT_STAGE, "unknown") ?: "unknown"
        val stageAt = prefs.getLong(KEY_EXPORT_STAGE_AT, 0L)
        val outputName = prefs.getString(KEY_EXPORT_OUTPUT_NAME, null)
        val expectedProcess = prefs.getString(KEY_EXPORT_PROCESS, context.packageName) ?: context.packageName
        val expectedPid = prefs.getInt(KEY_EXPORT_PID, -1)
        val exits = if (Build.VERSION.SDK_INT >= 30) {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            runCatching { manager?.getHistoricalProcessExitReasons(context.packageName, 0, 16).orEmpty() }.getOrDefault(emptyList())
        } else emptyList()
        val matched = exits.firstOrNull { info ->
            info.timestamp >= started && info.timestamp <= System.currentTimeMillis() &&
                info.processName == expectedProcess && info.pid == expectedPid
        }
        val classification = matched?.let(::classifyExitReason) ?: "unknown / no correlated process-exit record"
        val traceNote = matched?.let { info ->
            val traceAvailable = runCatching { info.traceInputStream?.use { true } ?: false }.getOrDefault(false)
            when {
                !traceAvailable -> "OS trace: unavailable."
                info.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ->
                    "OS trace: native tombstone stream exists, but it is protobuf and was not parsed or attached."
                else -> "OS trace: stream exists but was not copied or interpreted in this diagnostic."
            }
        } ?: "OS trace: unavailable."
        val matchedProcess = matched?.processName?.take(160) ?: "none"
        val exitTime = matched?.timestamp?.let { SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(it)) } ?: "none"
        val report = formatReport(
            context,
            if (matched == null) "Export was pending at previous launch; process exit could not be correlated" else "Export process ended unexpectedly",
            buildString {
                appendLine("Build commit: ${com.example.BuildConfig.GIT_COMMIT}")
                appendLine("Export started: ${if (started > 0) started else "unknown"} (UTC epoch ms)")
                appendLine("Last durable stage: $stage (recorded at ${if (stageAt > 0L) stageAt else "unknown"} UTC epoch ms)")
                appendLine("Exit classification: $classification")
                if (Build.VERSION.SDK_INT < 30) appendLine("OS process-exit metadata requires Android 11 / API 30 or newer.")
                appendLine("Exit process: $matchedProcess")
                appendLine("Exit PID: ${matched?.pid ?: "unknown"}")
                appendLine("Exit time: $exitTime")
                appendLine("$traceNote")
                appendLine("No trace was uploaded or shared. This record is based on OS exit metadata and may not prove the export caused process death.")
            }
        )
        saveReport(context, report, synchronous = true)
        outputName?.let { deleteIncompleteStagingOutput(context, it) }
        prefs.edit().putBoolean(KEY_EXPORT_ACTIVE, false).remove(KEY_EXPORT_STARTED).remove(KEY_EXPORT_OUTPUT_NAME).remove(KEY_EXPORT_PROCESS).commit()
    }

    @android.annotation.TargetApi(30)
    private fun classifyExitReason(info: android.app.ApplicationExitInfo): String = when (info.reason) {
        android.app.ApplicationExitInfo.REASON_CRASH -> "Java app crash"
        android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
        android.app.ApplicationExitInfo.REASON_ANR -> "ANR"
        android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
        android.app.ApplicationExitInfo.REASON_OTHER -> "other"
        else -> "unknown (reason code ${info.reason})"
    }

    private fun deleteIncompleteStagingOutput(context: Context, basename: String) {
        if (basename.isBlank() || basename != java.io.File(basename).name) return
        val movies = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)
            ?: java.io.File(context.filesDir, android.os.Environment.DIRECTORY_MOVIES)
        val staging = java.io.File(movies, ".cinema_cut_pro_staging")
        val candidate = java.io.File(staging, basename)
        val stagingCanonical = runCatching { staging.canonicalFile }.getOrNull() ?: return
        val candidateCanonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return
        if (candidateCanonical.parentFile == stagingCanonical && candidateCanonical.isFile) candidateCanonical.delete()
    }

    fun beginImport(context: Context, stage: String) {
        val preferences = preferences(context)
        preferences.edit()
            .putBoolean(KEY_IMPORT_ACTIVE, true)
            .putString(KEY_IMPORT_STAGE, stage)
            .putString(KEY_LAST_STAGE, stage)
            .commit()
    }

    fun updateImportStage(context: Context, stage: String) {
        preferences(context).edit()
            .putString(KEY_IMPORT_STAGE, stage)
            .putString(KEY_LAST_STAGE, stage)
            .commit()
    }

    fun finishImport(context: Context) {
        preferences(context).edit()
            .putBoolean(KEY_IMPORT_ACTIVE, false)
            .remove(KEY_IMPORT_STAGE)
            .commit()
    }

    /** Persist a handled playback/proxy/export failure without pretending it was an app crash or ANR. */
    fun recordHandledFailure(context: Context, title: String, stage: String, details: String) {
        val appContext = context.applicationContext
        ioScope.launch {
            saveReport(appContext, formatReport(appContext, title, "Stage: $stage\n$details"))
            preferences(appContext).edit().putString(KEY_LAST_STAGE, stage).apply()
        }
    }

    /** Bounded throwable chain/stack for explicit user review and copying; never uploads or logs it. */
    fun describeThrowable(error: Throwable, maxChars: Int = 24_000): String {
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        val raw = buildString {
            var current: Throwable? = error
            var depth = 0
            while (current != null && depth < 12 && seen.add(current)) {
                val throwable = current
                appendLine(if (depth == 0) "Exception" else "Caused by")
                appendLine("${throwable.javaClass.name}: ${throwable.message.orEmpty()}")
                if (throwable is android.media.MediaCodec.CodecException) {
                    appendLine("Codec diagnosticInfo: ${throwable.diagnosticInfo.take(240)}")
                    appendLine("Codec transient: ${throwable.isTransient}; recoverable: ${throwable.isRecoverable}")
                }
                val stack = StringWriter().also { writer -> throwable.printStackTrace(PrintWriter(writer)) }.toString()
                append(stack.lineSequence().take(96).joinToString("\n"))
                current = throwable.cause
                depth++
            }
            if (current != null) appendLine("[Cause chain truncated or cyclic]")
        }
        return sanitizeDiagnosticText(raw).take(maxChars)
    }

    fun recordFailure(context: Context, title: String, stage: String, error: Throwable) {
        val appContext = context.applicationContext
        val details = "Stage: $stage\n${describeThrowable(error)}"
        ioScope.launch {
            saveReport(appContext, formatReport(appContext, title, details))
            preferences(appContext).edit().putString(KEY_LAST_STAGE, stage).apply()
        }
    }

    fun hasReport(context: Context): Boolean =
        !preferences(context).getString(KEY_REPORT, null).isNullOrBlank()

    fun getReport(context: Context): String {
        val preferences = preferences(context)
        preferences.getString(KEY_REPORT, null)?.takeIf(String::isNotBlank)?.let { return it }
        val lastStage = preferences.getString(KEY_LAST_STAGE, "none recorded") ?: "none recorded"
        return formatReport(
            context.applicationContext,
            "No saved crash report",
            "No uncaught Java crash or unexpected import shutdown has been recorded. Last import stage: $lastStage."
        )
    }

    fun getRecentReports(context: Context): List<String> {
        val raw = preferences(context).getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val json = org.json.JSONArray(raw)
            (0 until json.length()).mapNotNull { json.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }

    fun clearReport(context: Context) {
        preferences(context).edit().remove(KEY_REPORT).remove(KEY_HISTORY).commit()
    }

    private fun saveReport(context: Context, report: String, synchronous: Boolean = false) {
        val prefs = preferences(context)
        synchronized(initializationLock) {
            val previous = getRecentReports(context)
            val history = (listOf(report.take(MAX_HISTORY_ITEM_LENGTH)) + previous)
                .distinct()
                .take(MAX_HISTORY_COUNT)
            val array = org.json.JSONArray()
            history.forEach(array::put)
            val editor = prefs.edit()
                .putString(KEY_REPORT, report)
                .putString(KEY_HISTORY, array.toString())
            if (synchronous) editor.commit() else editor.apply()
        }
    }

    private fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun sanitizeDiagnosticText(detail: String): String = detail
        .replace(Regex("(?:content|file)://[^\\s,)]+", RegexOption.IGNORE_CASE), "[media-uri]")
        .replace(Regex("/(?:data|storage|sdcard|mnt)/[^\\s,)]+", RegexOption.IGNORE_CASE), "[device-path]")
        .replace(Regex("[A-Za-z]:\\\\[^\\s,)]+"), "[device-path]")

    private fun formatReport(context: Context, title: String, detail: String): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "unknown"
        val device = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val sanitizedDetail = sanitizeDiagnosticText(detail)
        return buildString {
            appendLine("Cinema Cut Pro diagnostic report")
            appendLine("Time: $timestamp")
            appendLine("App version: $appVersion")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Device: $device")
            appendLine("Issue: $title")
            appendLine()
            append(sanitizedDetail)
        }.take(MAX_REPORT_LENGTH)
    }
}
