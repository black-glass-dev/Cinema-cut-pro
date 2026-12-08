package com.example.timeline.export.backend

import com.example.timeline.core.TimelineProject
import com.example.timeline.export.model.ExportBackendType
import com.example.timeline.export.model.ExportSettings

/** Never selects a backend unless the backend both exists and validates the exact edit. */
class ExportBackendSelector(private val factory: ExportBackendFactory) {

    fun selectOptimalBackend(
        settings: ExportSettings,
        project: TimelineProject,
        onStage: (String) -> Unit = {}
    ): ExportBackend? {
        val backends = factory.createAllBackends(onStage)
        val candidate = backends.firstOrNull { it.backendType == ExportBackendType.MEDIA3_TRANSFORMER } ?: return null
        onStage("selector: query backend capabilities")
        if (!candidate.getCapabilities().backendAvailable) return null
        onStage("selector: validate project and settings")
        return candidate.takeIf { it.validate(settings, project).isValid }
    }
}
