package com.example.timeline.export

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.diagnostics.CrashDiagnostics
import com.example.timeline.core.TimelineProject
import com.example.timeline.export.backend.ExportBackend
import com.example.timeline.export.backend.ExportBackendFactory
import com.example.timeline.export.backend.ExportBackendSelector
import com.example.timeline.export.model.ExportJob
import com.example.timeline.export.model.ExportJobStatus
import com.example.timeline.export.model.ExportSettings
import com.example.timeline.export.service.ExportCancelController
import com.example.timeline.export.service.ExportForegroundService
import com.example.timeline.export.service.ExportNotification
import com.example.timeline.export.service.ExportProgressRepository
import com.example.timeline.export.service.ExportedVideoPublisher
import com.example.timeline.export.service.ExportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

object BatchExportManager {
    data class QueuedExport(
        val project: TimelineProject,
        val settings: ExportSettings,
        val outputFile: File
    )

    private val exportLock = Any()
    private val exportQueue = mutableListOf<QueuedExport>()
    private var serviceJobActive = false
    @Volatile var currentExport: QueuedExport? = null
    @Volatile var currentBackend: ExportBackend? = null
    val queueState = MutableStateFlow<List<QueuedExport>>(emptyList())
    val exportState = ExportProgressRepository.exportState

    /** Adds an export without starting the foreground worker, for a staged batch queue. */
    fun enqueueExport(project: TimelineProject, settings: ExportSettings, outputFile: File) {
        synchronized(exportLock) {
            exportQueue.add(QueuedExport(project, settings, outputFile))
            queueState.value = exportQueue.toList()
        }
    }

    fun startExport(context: Context, project: TimelineProject, settings: ExportSettings, outputFile: File) {
        enqueueExport(project, settings, outputFile)
        startQueuedExports(context)
    }

    fun startQueuedExports(context: Context) {
        val shouldStartService = synchronized(exportLock) {
            if (!serviceJobActive && currentExport == null && exportQueue.isNotEmpty()) {
                serviceJobActive = true
                true
            } else {
                false
            }
        }
        if (shouldStartService) startNextInQueue(context)
    }

    private fun startNextInQueue(context: Context) {
        val promoted = synchronized(exportLock) {
            when {
                currentExport != null -> false
                exportQueue.isEmpty() -> {
                    serviceJobActive = false
                    false
                }
                else -> promoteNextQueuedExportLocked()
            }
        }
        if (!promoted) return
        val intent = Intent(context, ExportForegroundService::class.java).apply {
            action = "ACTION_START_EXPORT"
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    /** Promotes the next queued job for the already-running foreground service. */
    fun promoteNextQueuedExport(): Boolean = synchronized(exportLock) {
        promoteNextQueuedExportLocked()
    }

    private fun promoteNextQueuedExportLocked(): Boolean {
        if (currentExport != null || exportQueue.isEmpty()) return false
        currentExport = exportQueue.removeAt(0)
        queueState.value = exportQueue.toList()
        ExportCancelController.reset()
        ExportProgressRepository.updateState(ExportState.Exporting("Preparing", 0, 1, 0f, 0L, 0L))
        return true
    }

    /** Called only after the foreground service's worker has stopped. */
    fun onExportServiceStopped(context: Context) {
        val shouldRestart = synchronized(exportLock) {
            serviceJobActive = false
            if (currentExport == null && exportQueue.isNotEmpty()) {
                serviceJobActive = true
                true
            } else {
                false
            }
        }
        if (shouldRestart) startNextInQueue(context)
    }

    fun cancelExport(context: Context) {
        ExportCancelController.cancel()
        currentBackend?.cancel(currentExport?.settings?.exportId ?: "")
        // runExportInternal owns backend release after its Transformer teardown has completed.
        currentBackend = null

        ExportProgressRepository.updateState(ExportState.Idle)
        val intent = Intent(context, ExportForegroundService::class.java).apply {
            action = "ACTION_CANCEL_EXPORT"
        }
        context.startService(intent)

        synchronized(exportLock) {
            exportQueue.clear()
            queueState.value = emptyList()
            currentExport = null
        }
    }

    fun setIdle() {
        ExportProgressRepository.updateState(ExportState.Idle)
    }

    suspend fun runExportInternal(serviceContext: Context) {
        val export = currentExport ?: return
        val project = export.project
        val settings = export.settings
        val outputFile = export.outputFile
        val jobId = settings.exportId
        val startTimeMs = System.currentTimeMillis()
        var selectedBackend: ExportBackend? = null
        var mediaResourceLease: com.example.timeline.media.MediaResourceCoordinator.Lease? = null
        var shouldAdvanceQueue = false
        CrashDiagnostics.beginExport(serviceContext, outputFile, "media resource coordination")

        try {
            CrashDiagnostics.updateExportStage(serviceContext, "resource coordination: waiting for proxy teardown and preview release")
            mediaResourceLease = com.example.timeline.media.MediaResourceCoordinator.acquireExport()
            CrashDiagnostics.updateExportStage(serviceContext, "backend selection: construct factory and selector")
            val factory = ExportBackendFactory(serviceContext)
            val selector = ExportBackendSelector(factory)
            val backend = selector.selectOptimalBackend(settings, project) { stage ->
                CrashDiagnostics.updateExportStage(serviceContext, stage)
            }
            if (backend == null) {
                val validation = factory.validateWithAvailableBackend(settings, project) { stage ->
                    CrashDiagnostics.updateExportStage(serviceContext, stage)
                }
                val details = validation.unsupportedFeatures.joinToString("\n")
                    .ifBlank { validation.errorMessage ?: "No compatible real export backend is available for this edit." }
                val errorMsg = "Export validation failed:\n$details"
                ExportProgressRepository.updateState(ExportState.Error(errorMsg))
                ExportNotification.showErrorNotification(serviceContext, "Export Validation Failed")
                shouldAdvanceQueue = true
                return
            }
            selectedBackend = backend
            currentBackend = backend

            // Backend constraints are shared with ExportSettingsViewModel. These remaining checks
            // are runtime-only source accessibility and free-space checks, not generic codec rules.
            CrashDiagnostics.updateExportStage(serviceContext, "runtime validation")
            val validationErrors = com.example.timeline.export.validation.ExportValidator
                .validate(serviceContext, project, settings)
            if (validationErrors.isNotEmpty()) {
                val errorMsg = "Export preparation failed:\n" + validationErrors.joinToString("\n") { it.message }
                ExportProgressRepository.updateState(ExportState.Error(errorMsg))
                ExportNotification.showErrorNotification(serviceContext, "Export Preparation Failed")
                shouldAdvanceQueue = true
                return
            }

            val job = ExportJob(
                jobId = jobId,
                projectId = project.id,
                settings = settings,
                status = ExportJobStatus.QUEUED,
                outputUri = outputFile.absolutePath
            )

            CrashDiagnostics.updateExportStage(serviceContext, "backend prepare")
            if (!backend.prepare(job)) {
                val errorMsg = "The MP4 export backend could not prepare the app-owned staging file. Existing files were left untouched."
                ExportProgressRepository.updateState(ExportState.Error(errorMsg))
                ExportNotification.showErrorNotification(serviceContext, errorMsg)
                shouldAdvanceQueue = true
                return
            }

            var lastNotificationTime = 0L
            var receivedTerminalProgress = false
            var backendCompleted = false
            var totalFrames = 0L

            CrashDiagnostics.updateExportStage(serviceContext, "render")
            backend.render(job) { progress ->
                if (ExportCancelController.isCancelled) return@render
                if (progress.totalFrames > 0L) totalFrames = progress.totalFrames

                val now = System.currentTimeMillis()
                val elapsedMs = now - startTimeMs
                val percentFinished = (progress.progressPercent / 100f).coerceIn(0f, 1f)
                val estimatedRemaining = if (percentFinished >= 0.99f || progress.currentStage.contains("finaliz", ignoreCase = true) || progress.currentStage.contains("verif", ignoreCase = true)) 0L else if (percentFinished > 0f && percentFinished < 1f) {
                    ((elapsedMs / percentFinished) - elapsedMs).toLong().coerceAtLeast(0L)
                } else 0L

                val stageString = when (progress.status) {
                    ExportJobStatus.RENDERING_VIDEO -> "Rendering Video"
                    ExportJobStatus.RENDERING_AUDIO -> "Rendering Audio"
                    ExportJobStatus.ENCODING -> progress.currentStage.ifBlank { "Encoding" }
                    ExportJobStatus.MUXING -> "Muxing"
                    else -> progress.currentStage.ifBlank { "Processing" }
                }

                when (progress.status) {
                    ExportJobStatus.COMPLETED -> {
                        receivedTerminalProgress = true
                        backendCompleted = true
                        shouldAdvanceQueue = true
                    }
                    ExportJobStatus.FAILED -> {
                        receivedTerminalProgress = true
                        shouldAdvanceQueue = true
                        val errorMsg = progress.errorMessage ?: "Export failed"
                        ExportProgressRepository.updateState(ExportState.Error(errorMsg))
                        ExportNotification.showErrorNotification(serviceContext, errorMsg)
                        outputFile.delete()
                    }
                    else -> {
                        ExportProgressRepository.updateState(
                            ExportState.Exporting(
                                stage = stageString,
                                renderedFrames = progress.renderedFrames,
                                totalFrames = progress.totalFrames,
                                percent = percentFinished,
                                elapsedMs = elapsedMs,
                                estimatedRemainingMs = estimatedRemaining
                            )
                        )

                        if (now - lastNotificationTime > 500) {
                            ExportNotification.updateProgress(
                                serviceContext,
                                progress.progressPercent.toInt().coerceIn(0, 100),
                                "$stageString ${progress.progressPercent.toInt().coerceIn(0, 100)}%"
                            )
                            lastNotificationTime = now
                        }
                    }
                }
            }

            if (backendCompleted && ExportCancelController.isCancelled) {
                outputFile.delete()
            } else if (backendCompleted) {
                val saveDestination = when {
                    settings.outputDirectoryUri.isNotBlank() -> "selected folder"
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q -> "Movies/CinemaCutPro"
                    else -> "App storage"
                }
                CrashDiagnostics.updateExportStage(serviceContext, "publish")
                val saveStartedAtMs = System.currentTimeMillis()
                ExportProgressRepository.updateState(
                    ExportState.Exporting(
                        stage = "Saving to $saveDestination",
                        renderedFrames = totalFrames,
                        totalFrames = totalFrames,
                        percent = 0.99f,
                        elapsedMs = saveStartedAtMs - startTimeMs,
                        estimatedRemainingMs = 0L
                    )
                )
                var lastCopyUiUpdateTime = 0L
                var lastCopyNotificationTime = 0L
                val exportedVideo = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ExportedVideoPublisher.publish(
                        context = serviceContext,
                        stagingFile = outputFile,
                        outputDirectoryUri = settings.outputDirectoryUri,
                        displayNameBase = settings.outputFileName,
                        isCancelled = { ExportCancelController.isCancelled }
                    ) { copiedBytes, totalBytes ->
                        val copyFraction = if (totalBytes > 0L) {
                            (copiedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                        val percent = (0.99f + 0.01f * copyFraction).coerceIn(0.99f, 1f)
                        val now = System.currentTimeMillis()
                        if (now - lastCopyUiUpdateTime >= 100L || copiedBytes >= totalBytes) {
                            ExportProgressRepository.updateState(
                                ExportState.Exporting(
                                    stage = "Saving to $saveDestination",
                                    renderedFrames = totalFrames,
                                    totalFrames = totalFrames,
                                    percent = percent,
                                    elapsedMs = now - startTimeMs,
                                    estimatedRemainingMs = 0L
                                )
                            )
                            lastCopyUiUpdateTime = now
                        }
                        if (now - lastCopyNotificationTime > 500L || copiedBytes >= totalBytes) {
                            ExportNotification.updateProgress(
                                serviceContext,
                                (percent * 100f).toInt().coerceIn(99, 100),
                                "Saving to $saveDestination"
                            )
                            lastCopyNotificationTime = now
                        }
                    }
                }
                ExportProgressRepository.updateState(ExportState.Completed(exportedVideo))
                ExportNotification.showCompletedNotification(serviceContext, exportedVideo)
            }

            if (!receivedTerminalProgress && !ExportCancelController.isCancelled) {
                val errorMsg = "The export backend stopped without reporting success or failure."
                ExportProgressRepository.updateState(ExportState.Error(errorMsg))
                ExportNotification.showErrorNotification(serviceContext, errorMsg)
                outputFile.delete()
                shouldAdvanceQueue = true
            }
        } catch (cancelled: CancellationException) {
            outputFile.delete()
            shouldAdvanceQueue = true
            CrashDiagnostics.finishExport(serviceContext, "cancelled")
            ExportProgressRepository.updateState(ExportState.Idle)
            throw cancelled
        } catch (failure: Exception) {
            val mappedError = com.example.timeline.export.validation.ExportErrorMapper.mapExceptionToError(failure)
            val recoveryActions = com.example.timeline.export.validation.ExportErrorMapper.getRecoveryActions(mappedError)
            Log.e("BatchExportManager", "Export failed: ${mappedError.message}", mappedError.exception)

            val errorMsg = mappedError.message + if (recoveryActions.isNotEmpty()) {
                "\n\nSuggested actions:\n" + recoveryActions.joinToString("\n") { "- " + it.name.replace('_', ' ') }
            } else ""

            ExportProgressRepository.updateState(ExportState.Error(errorMsg))
            ExportNotification.showErrorNotification(serviceContext, errorMsg)
            outputFile.delete()
            shouldAdvanceQueue = true
        } finally {
            if (shouldAdvanceQueue) CrashDiagnostics.finishExport(serviceContext, "finished")
            runCatching { selectedBackend?.release() }
            runCatching { mediaResourceLease?.release() }
            mediaResourceLease = null
            if (currentBackend === selectedBackend) currentBackend = null
            if (shouldAdvanceQueue) {
                synchronized(exportLock) {
                    if (currentExport?.settings?.exportId == jobId) currentExport = null
                }
            }
        }
    }
}
