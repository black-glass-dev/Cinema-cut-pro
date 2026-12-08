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

/** Persists the last Java crash and import-stage breadcrumb so a user can copy it after relaunch. */
object CrashDiagnostics {
    private const val PREFS_NAME = "crash_diagnostics"
    private const val KEY_REPORT = "last_report"
    private const val KEY_IMPORT_ACTIVE = "import_active"
    private const val KEY_IMPORT_STAGE = "import_stage"
    private const val KEY_LAST_STAGE = "last_import_stage"
    private const val MAX_REPORT_LENGTH = 48_000

    @Volatile private var initialized = false
    private val initializationLock = Any()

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
                preferences.edit()
                    .putString(
                        KEY_REPORT,
                        formatReport(
                            context = appContext,
                            title = "App stopped unexpectedly during media import",
                            detail = "The previous process ended before the import finished. Last recorded stage: $stage. " +
                                "This can indicate an Android/native crash; no Java stack trace was available."
                        )
                    )
                    .commit()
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
                    preferences.edit()
                        .putString(KEY_REPORT, formatReport(appContext, title, details))
                        .commit()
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
        val preferences = preferences(context)
        preferences.edit()
            .putString(KEY_REPORT, formatReport(context.applicationContext, title, "Stage: $stage\\n$details"))
            .putString(KEY_LAST_STAGE, stage)
            .commit()
    }

    fun recordFailure(context: Context, title: String, stage: String, error: Throwable) {
        val details = buildString {
            appendLine("Stage: $stage")
            appendLine("Exception: ${error.javaClass.name}: ${error.message.orEmpty()}")
            val stack = StringWriter().also { writer -> error.printStackTrace(PrintWriter(writer)) }.toString()
            append(stack)
        }
        val preferences = preferences(context)
        preferences.edit()
            .putString(KEY_REPORT, formatReport(context.applicationContext, title, details))
            .putString(KEY_LAST_STAGE, stage)
            .commit()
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

    fun clearReport(context: Context) {
        preferences(context).edit().remove(KEY_REPORT).commit()
    }

    private fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun formatReport(context: Context, title: String, detail: String): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "unknown"
        val device = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val sanitizedDetail = detail
            .replace(Regex("(?:content|file)://[^\\s,)]+", RegexOption.IGNORE_CASE), "[media-uri]")
            .replace(Regex("/(?:data|storage|sdcard|mnt)/[^\\s,)]+", RegexOption.IGNORE_CASE), "[device-path]")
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
