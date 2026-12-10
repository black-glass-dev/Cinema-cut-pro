package com.example.timeline.export

import com.example.timeline.export.model.ExportJobStatus

/** Presentation mapping shared by the service's progress state and its Compose screen. */
internal fun exportProgressStage(status: ExportJobStatus, backendStage: String): String = when (status) {
    ExportJobStatus.RENDERING_VIDEO -> "Rendering Video"
    ExportJobStatus.RENDERING_AUDIO -> "Rendering Audio"
    ExportJobStatus.ENCODING -> backendStage.ifBlank { "Encoding" }
    ExportJobStatus.MUXING -> "Muxing"
    else -> backendStage.ifBlank { "Processing" }
}

/** At 99% or during finalization, the duration is unknown; the screen omits the ETA row. */
internal fun exportEtaIsKnown(percent: Float, stage: String): Boolean =
    percent.isFinite() && percent >= 0f && percent < 0.99f &&
        !stage.contains("finaliz", ignoreCase = true) &&
        !stage.contains("verif", ignoreCase = true)
