package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.adjustments.AdjustmentStack
import com.example.timeline.core.SnapshotCommand
import com.example.timeline.core.mainLayerTrack
import com.example.timeline.ui.TimelineViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.model.colorgrade.GradeAutosaveHook
import com.example.model.colorgrade.ColorGradeStack
import com.example.model.colorgrade.engine.ColorGradeAdjustmentMapper
import com.example.model.colorgrade.GradeKeyframeManager

class ColorAdjustmentViewModel(
    private val timelineViewModel: TimelineViewModel
) : ViewModel() {
    companion object {
        const val BASIC_ADJUSTMENT_TARGET_KEY = "basicAdjustmentTargetClipId"
    }

    private var dragStartProject: com.example.timeline.core.TimelineProject? = null
    private var dragStartClipId: String? = null

    // UI state flows from timelineViewModel
    val dragInProgress = MutableStateFlow(false)
    val isEyedropperActive = MutableStateFlow(false)

    fun toggleEyedropper() {
        isEyedropperActive.value = !isEyedropperActive.value
    }

    fun applyEyedropperColor(r: Float, g: Float, b: Float) {
        val hsl = FloatArray(3)
        com.example.model.colorgrade.engine.ColorMath.rgb2hsl(r, g, b, hsl)

        val state = timelineViewModel.uiState.value
        val clipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == clipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == clipId }
        if (clipIndex != -1) {
            val clip = track.clips[clipIndex]
            val grade = clip.colorGrade
            val newHsl = grade.hslAdjustments.copy(
                enabled = true,
                hueCenter = hsl[0],
                saturationMin = (hsl[1] - 0.1f).coerceAtLeast(0f),
                saturationMax = (hsl[1] + 0.1f).coerceAtMost(1f),
                luminanceMin = (hsl[2] - 0.1f).coerceAtLeast(0f),
                luminanceMax = (hsl[2] + 0.1f).coerceAtMost(1f)
            )

            beginAdjustmentDrag()
            updateColorGradeLive(grade.copy(hslAdjustments = newHsl))
            endAdjustmentDrag("Eyedropper Sample")
            isEyedropperActive.value = false
        }
    }

    fun beginAdjustmentDrag(targetClipId: String? = null) {
        if (dragInProgress.value) return
        val state = timelineViewModel.uiState.value
        dragStartProject = state.project
        dragStartClipId = targetClipId ?: state.selectedClipId
        dragInProgress.value = true
    }

    fun endAdjustmentDrag(actionType: String = "Color Grade Change") {
        val projectBefore = dragStartProject
        val stateAfter = timelineViewModel.uiState.value
        val targetClipId = dragStartClipId ?: stateAfter.selectedClipId

        // A color gesture can update more than colorGrade: the shared preview params, a selected
        // node, or both. Snapshot the complete metadata edit so undo/redo restores the rendered
        // state instead of reverting only the UI model while leaving mirrored shader values behind.
        if (projectBefore != null && projectBefore != stateAfter.project) {
            timelineViewModel.pushHistoryCommand(
                SnapshotCommand(
                    commandName = actionType,
                    projectBefore = projectBefore,
                    projectAfter = stateAfter.project,
                    affectedClipIds = targetClipId?.let(::listOf).orEmpty()
                )
            )
        }
        dragStartProject = null
        dragStartClipId = null
        dragInProgress.value = false

        GradeAutosaveHook.onGestureEnded(viewModelScope) {
            timelineViewModel.forceSaveProject()
        }
    }

    fun selectAdjustmentTarget(targetType: com.example.model.adjustments.TargetType, targetId: String) {
        // Implementation stub
    }

    fun getSelectedClipAdjustmentStack(): AdjustmentStack? {
        val selectedClipId = timelineViewModel.uiState.value.selectedClipId ?: return null
        return timelineViewModel.uiState.value.project.tracks.flatMap { it.clips }.find { it.id == selectedClipId }?.adjustments
    }

    private var clipboardAdjustments: AdjustmentStack? = null

    fun copyAdjustmentsFromSelectedClip() {
        clipboardAdjustments = getSelectedClipAdjustmentStack()?.copy()
    }

    fun pasteAdjustmentsToSelectedClip() {
        val stack = clipboardAdjustments ?: return
        val state = timelineViewModel.uiState.value
        val clipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == clipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == clipId }
        if (clipIndex < 0) return
        val currentStack = track.clips[clipIndex].adjustments
        val sourceClip = state.project.tracks.flatMap { it.clips }.find { it.adjustments.stackId == stack.stackId }
        val newGrade = sourceClip?.colorGrade?.copy()
            ?: com.example.model.colorgrade.ColorGradeHelper.defaultColorGrade(clipId)

        beginAdjustmentDrag()
        val newStack = currentStack.copy(params = stack.params.copy())
        val oldClip = track.clips[clipIndex]
        val newClip = oldClip.copy(adjustments = newStack, colorGrade = newGrade)
        val newTracks = state.project.tracks.map {
            if (it.id == track.id) {
                val clipsMutable = it.clips.toMutableList()
                clipsMutable[clipIndex] = newClip
                it.copy(clips = clipsMutable)
            } else it
        }
        timelineViewModel.updateStateWithoutHistory(state.project.copy(tracks = newTracks))
        endAdjustmentDrag("Paste Grade")
    }

    fun saveAdjustmentPreset(name: String) {
        val stack = getSelectedClipGrade() ?: return
        com.example.model.colorgrade.ColorGradePresetManager.savePreset(name, "", stack)
    }

    fun applyAdjustmentPreset(presetId: String) {
        val targetClipId = timelineViewModel.uiState.value.selectedClipId ?: return
        val presets = com.example.model.colorgrade.ColorGradePresetManager.presets.value.flatMap { it.presets }
        val preset = presets.find { it.presetId == presetId } ?: return
        val currentGrade = getSelectedClipGrade() ?: return

        val newGrade = com.example.model.colorgrade.ColorGradeHelper.applyPreset(currentGrade, preset)
        beginAdjustmentDrag()
        updateColorGradeLive(newGrade)
        endAdjustmentDrag("ApplyPresetCommand")
    }

    private fun getSelectedClipGrade(): ColorGradeStack? {
        val selectedClipId = timelineViewModel.uiState.value.selectedClipId ?: return null
        return timelineViewModel.uiState.value.project.tracks.flatMap { it.clips }.find { it.id == selectedClipId }?.colorGrade
    }

    fun addOrUpdateKeyframe(parameterId: String, frame: Long, value: Float) {
        val grade = getSelectedClipGrade() ?: return
        beginAdjustmentDrag()
        val newGrade = GradeKeyframeManager.addOrUpdateKeyframe(grade, parameterId, frame, value)
        updateColorGradeLive(newGrade)
        endAdjustmentDrag("AddKeyframeCommand")
    }

    fun removeKeyframe(parameterId: String, frame: Long) {
        val grade = getSelectedClipGrade() ?: return
        beginAdjustmentDrag()
        val newGrade = GradeKeyframeManager.removeKeyframe(grade, parameterId, frame)
        updateColorGradeLive(newGrade)
        endAdjustmentDrag("RemoveKeyframeCommand")
    }

    fun toggleBeforeAfter() {
        // Handled directly via UI state temporarily, but can be maintained here
    }

    /**
     * Returns an existing basic grade layer for this video clip or creates one on first edit.
     * Adjustment lanes are kept above the video rows so preview/export resolve the same scope.
     */
    fun ensureBasicAdjustmentLayer(targetClipId: String): com.example.timeline.core.TimelineClip? {
        val state = timelineViewModel.uiState.value
        val project = state.project
        val targetPair = project.tracks.withIndex().asSequence()
            .filter { it.value.type == com.example.timeline.core.TrackType.VIDEO }
            .flatMap { indexed -> indexed.value.clips.asSequence().map { indexed.value to it } }
            .firstOrNull { (_, clip) -> clip.id == targetClipId && clip.type != com.example.timeline.core.ClipType.ADJUSTMENT }
            ?: return null
        val (_, targetClip) = targetPair
        if (targetClip.duration <= 0L) return null

        val mainTrack = project.mainLayerTrack() ?: return null
        if (mainTrack.clips.none { it.isEnabled && it.type != com.example.timeline.core.ClipType.ADJUSTMENT }) return null

        val existing = project.tracks.asSequence()
            .filter { it.type == com.example.timeline.core.TrackType.ADJUSTMENT && it.isVisible }
            .flatMap { it.clips.asSequence() }
            .firstOrNull {
                it.type == com.example.timeline.core.ClipType.ADJUSTMENT &&
                    it.metadata[BASIC_ADJUSTMENT_TARGET_KEY] == targetClip.id
            }
        if (existing != null) return existing

        val adjustmentTrack = project.tracks.firstOrNull { it.type == com.example.timeline.core.TrackType.ADJUSTMENT }
        if (adjustmentTrack?.isLocked == true) return null
        val track = adjustmentTrack ?: com.example.timeline.core.TimelineTrack(
            name = "Adjustment Layer",
            type = com.example.timeline.core.TrackType.ADJUSTMENT,
            isVisible = true
        )
        val layerId = java.util.UUID.randomUUID().toString()
        val layer = com.example.timeline.core.TimelineClip(
            id = layerId,
            trackId = track.id,
            mediaId = "adjustment_layer_internal",
            name = "Basic Adjustment",
            sourceIn = 0L,
            sourceOut = targetClip.duration,
            timelineStart = targetClip.timelineStart,
            type = com.example.timeline.core.ClipType.ADJUSTMENT,
            metadata = mapOf(BASIC_ADJUSTMENT_TARGET_KEY to targetClip.id),
            adjustments = AdjustmentStack(
                stackId = "basic_adjustment_$layerId",
                targetType = com.example.model.adjustments.TargetType.ADJUSTMENT_LAYER,
                targetId = layerId
            )
        )
        val updatedTrack = track.copy(clips = track.clips + layer, isVisible = true)
        val newTracks = project.tracks.filterNot { it.id == track.id } + updatedTrack
        timelineViewModel.updateStateWithoutHistory(project.copy(tracks = newTracks))
        return layer
    }

    /** Mutates a grading-layer parameter live; the surrounding pointer gesture commits one undo step. */
    fun updateAdjustmentLayerParamLive(layerClipId: String, parameterId: String, value: Float) {
        val state = timelineViewModel.uiState.value
        val newTracks = state.project.tracks.map { track ->
            if (track.type != com.example.timeline.core.TrackType.ADJUSTMENT) return@map track
            track.copy(clips = track.clips.map { clip ->
                if (clip.id == layerClipId && clip.type == com.example.timeline.core.ClipType.ADJUSTMENT) {
                    clip.copy(adjustments = clip.adjustments.updateParam(parameterId, value))
                } else clip
            })
        }
        val newProject = state.project.copy(tracks = newTracks)
        if (newProject != state.project) timelineViewModel.updateStateWithoutHistory(newProject)
    }

    fun updateAdjustmentLayerParamsLive(
        layerClipId: String,
        updater: (com.example.model.adjustments.VideoAdjustmentParams) -> com.example.model.adjustments.VideoAdjustmentParams
    ) {
        val state = timelineViewModel.uiState.value
        val newTracks = state.project.tracks.map { track ->
            if (track.type != com.example.timeline.core.TrackType.ADJUSTMENT) return@map track
            track.copy(clips = track.clips.map { clip ->
                if (clip.id == layerClipId && clip.type == com.example.timeline.core.ClipType.ADJUSTMENT) {
                    val nextParams = com.example.model.adjustments.AdjustmentValidation.clampAll(updater(clip.adjustments.params))
                    clip.copy(adjustments = clip.adjustments.copy(params = nextParams))
                } else clip
            })
        }
        val newProject = state.project.copy(tracks = newTracks)
        if (newProject != state.project) timelineViewModel.updateStateWithoutHistory(newProject)
    }

    /** Resets one parameter on an adjustment layer without creating intermediate history entries. */
    fun resetAdjustmentLayerParamLive(layerClipId: String, parameterId: String) {
        val state = timelineViewModel.uiState.value
        val newTracks = state.project.tracks.map { track ->
            if (track.type != com.example.timeline.core.TrackType.ADJUSTMENT) return@map track
            track.copy(clips = track.clips.map { clip ->
                if (clip.id == layerClipId && clip.type == com.example.timeline.core.ClipType.ADJUSTMENT) {
                    clip.copy(adjustments = clip.adjustments.resetParam(parameterId))
                } else clip
            })
        }
        val newProject = state.project.copy(tracks = newTracks)
        if (newProject != state.project) timelineViewModel.updateStateWithoutHistory(newProject)
    }

    fun createAdjustmentLayer() {
        val state = timelineViewModel.uiState.value
        val playheadFrame = timelineViewModel.playheadFrame.value
        val newClipId = java.util.UUID.randomUUID().toString()

        val newClip = com.example.timeline.core.TimelineClip(
            id = newClipId,
            name = "Adjustment Layer",
            trackId = "",
            mediaId = "adjustment_layer_internal",
            type = com.example.timeline.core.ClipType.ADJUSTMENT,
            timelineStart = playheadFrame,
            sourceIn = 0,
            sourceOut = 100,
            adjustments = AdjustmentStack(java.util.UUID.randomUUID().toString(), com.example.model.adjustments.TargetType.CLIP, newClipId)
        )

        var adjustmentTrack = state.project.tracks.find { it.type == com.example.timeline.core.TrackType.ADJUSTMENT }
        val newTracks = state.project.tracks.toMutableList()
        if (adjustmentTrack == null) {
            val newTrack = com.example.timeline.core.TimelineTrack(
                name = "Adjustment Track",
                type = com.example.timeline.core.TrackType.ADJUSTMENT,
                clips = emptyList()
            )
            val updatedClip = newClip.copy(trackId = newTrack.id)
            val newTrackWithClip = newTrack.copy(clips = listOf(updatedClip))
            newTracks.add(newTrackWithClip)
        } else {
            val updatedClip = newClip.copy(trackId = adjustmentTrack.id)
            val trackIndex = newTracks.indexOf(adjustmentTrack)
            val updatedTrack = adjustmentTrack.copy(clips = adjustmentTrack.clips + updatedClip)
            newTracks[trackIndex] = updatedTrack
        }

        val newProject = state.project.copy(tracks = newTracks)
        timelineViewModel.updateStateWithoutHistory(newProject) // or pushHistoryCommand based on design
    }

    fun applyAdjustmentToTrack() {
        // Implementation stub
    }

    fun evaluateCurrentFrameAdjustments(): com.example.model.adjustments.VideoAdjustmentParams =
        com.example.timeline.engine.GradeEvaluationEngine.evaluateFrame(
            timelineViewModel.uiState.value.project,
            timelineViewModel.playheadFrame.value
        )

    /** Explicit, undoable per-clip math migration; selecting the prior version reverses it. */
    fun setColorMathVersionForClip(clipId: String, version: Int) {
        val state = timelineViewModel.uiState.value
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { it.id == clipId } } ?: return
        val oldClip = track.clips.firstOrNull { it.id == clipId } ?: return
        val safeVersion = version.coerceIn(1, com.example.model.adjustments.VideoAdjustmentParams.CURRENT_COLOR_MATH_VERSION)
        if (oldClip.adjustments.params.colorMathVersion == safeVersion) return
        beginAdjustmentDrag(clipId)
        val updatedClip = oldClip.copy(
            adjustments = oldClip.adjustments.copy(
                params = oldClip.adjustments.params.copy(colorMathVersion = safeVersion),
                modifiedAt = System.currentTimeMillis()
            )
        )
        val updatedTrack = track.copy(clips = track.clips.map { if (it.id == clipId) updatedClip else it })
        val project = state.project.copy(tracks = state.project.tracks.map { if (it.id == track.id) updatedTrack else it })
        timelineViewModel.updateStateWithoutHistory(project)
        endAdjustmentDrag("Set color math v$safeVersion")
    }

    fun updateAdjustmentParamLive(parameterId: String, value: Float) {
        val state = timelineViewModel.uiState.value
        val clipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == clipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == clipId }

        if (clipIndex != -1) {
            val oldClip = track.clips[clipIndex]
            val newStack = oldClip.adjustments.updateParam(parameterId, value)
            val newClip = oldClip.copy(adjustments = newStack)
            val newTracks = state.project.tracks.map {
                if (it.id == track.id) {
                    val clipsMutable = it.clips.toMutableList()
                    clipsMutable[clipIndex] = newClip
                    it.copy(clips = clipsMutable)
                } else {
                    it
                }
            }
            val newProject = state.project.copy(tracks = newTracks)
            timelineViewModel.updateStateWithoutHistory(newProject)
        }
    }

    fun setLutId(lutId: String?) {
        val state = timelineViewModel.uiState.value
        val clipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == clipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == clipId }
        if (clipIndex < 0) return
        beginAdjustmentDrag()

        if (clipIndex != -1) {
            val oldClip = track.clips[clipIndex]
            val newParams = oldClip.adjustments.params.copy(lutId = lutId)
            val newStack = oldClip.adjustments.copy(params = newParams)
            val newClip = oldClip.copy(adjustments = newStack)
            val newTracks = state.project.tracks.map {
                if (it.id == track.id) {
                    val clipsMutable = it.clips.toMutableList()
                    clipsMutable[clipIndex] = newClip
                    it.copy(clips = clipsMutable)
                } else {
                    it
                }
            }
            val newProject = state.project.copy(tracks = newTracks)
            timelineViewModel.updateStateWithoutHistory(newProject)
        }
        endAdjustmentDrag("Set LUT")
    }

    fun updateColorGradeLive(
        newGrade: com.example.model.colorgrade.ColorGradeStack,
        colorLayerId: String? = null
    ) {
        val state = timelineViewModel.uiState.value
        val clipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == clipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == clipId }

        if (clipIndex != -1) {
            val oldClip = track.clips[clipIndex]

            // Node edits remain in the node stack. The clip-level grade and its mirrored shader
            // params are only updated when the regular (non-node) color panel is active.
            val newClip = if (colorLayerId == null) {
                val newParams = ColorGradeAdjustmentMapper.applyClipGradeChanges(
                    base = oldClip.adjustments.params,
                    previousGrade = oldClip.colorGrade,
                    newGrade = newGrade
                )
                oldClip.copy(
                    colorGrade = newGrade,
                    adjustments = oldClip.adjustments.copy(params = newParams)
                )
            } else {
                val newColorLayers = oldClip.colorLayers.copy(
                    layers = oldClip.colorLayers.layers.map { layer ->
                        if (layer.id == colorLayerId) layer.copy(grade = newGrade) else layer
                    }
                )
                oldClip.copy(colorLayers = newColorLayers)
            }
            val newTracks = state.project.tracks.map {
                if (it.id == track.id) {
                    val clipsMutable = it.clips.toMutableList()
                    clipsMutable[clipIndex] = newClip
                    it.copy(clips = clipsMutable)
                } else {
                    it
                }
            }
            val newProject = state.project.copy(tracks = newTracks)
            timelineViewModel.updateStateWithoutHistory(newProject)
            GradeAutosaveHook.onGradeChanged(viewModelScope) {
                timelineViewModel.forceSaveProject()
            }
        }
    }

    fun updateAdjustmentParam(parameterId: String, value: Float) {
        beginAdjustmentDrag()
        updateAdjustmentParamLive(parameterId, value)
        endAdjustmentDrag(parameterId)
    }

    fun resetAdjustmentParam(parameterId: String) {
        val state = timelineViewModel.uiState.value
        val targetClipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == targetClipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == targetClipId }
        if (clipIndex < 0) return
        beginAdjustmentDrag()

        if (clipIndex != -1) {
            val oldClip = track.clips[clipIndex]

            // Helper to pull default value correctly
            val defaultValue = when(parameterId) {
                "liftR", "liftG", "liftB" -> 0f
                "gammaR", "gammaG", "gammaB" -> 1f
                "gainR", "gainG", "gainB" -> 1f
                "offsetR", "offsetG", "offsetB" -> 0f
                "skinToneProtection" -> 0f
                "shadowBalanceR", "shadowBalanceG", "shadowBalanceB" -> 0f
                "midtoneBalanceR", "midtoneBalanceG", "midtoneBalanceB" -> 0f
                "highlightBalanceR", "highlightBalanceG", "highlightBalanceB" -> 0f
                "saturation" -> 1f
                "redChannelMultiplier", "greenChannelMultiplier", "blueChannelMultiplier" -> 1f
                else -> 0f // All other typical slider defaults are 0f
            }

            val newStack = oldClip.adjustments.updateParam(parameterId, defaultValue)
            val newClip = oldClip.copy(adjustments = newStack)
            val newTracks = state.project.tracks.map {
                if (it.id == track.id) {
                    val clipsMutable = it.clips.toMutableList()
                    clipsMutable[clipIndex] = newClip
                    it.copy(clips = clipsMutable)
                } else {
                    it
                }
            }
            val newProject = state.project.copy(tracks = newTracks)
            timelineViewModel.updateStateWithoutHistory(newProject)
        }

        endAdjustmentDrag(parameterId)
    }

    fun resetAllAdjustments() {
        val state = timelineViewModel.uiState.value
        val targetClipId = state.selectedClipId ?: return
        val track = state.project.tracks.firstOrNull { t -> t.clips.any { c -> c.id == targetClipId } } ?: return
        val clipIndex = track.clips.indexOfFirst { it.id == targetClipId }
        if (clipIndex < 0) return
        beginAdjustmentDrag()

        if (clipIndex != -1) {
            val oldClip = track.clips[clipIndex]
            val defaultStack = oldClip.adjustments.resetAll().copy(
                enabled = true,
                opacity = 1f,
                modifiedAt = System.currentTimeMillis()
            )
            val resetColorLayers = oldClip.colorLayers.copy(
                enabled = true,
                layers = oldClip.colorLayers.layers.map { layer ->
                    layer.copy(
                        enabled = true,
                        opacity = 1f,
                        grade = layer.grade.resetAllGrade()
                    )
                }
            )
            val newClip = oldClip.copy(
                adjustments = defaultStack,
                colorGrade = oldClip.colorGrade.resetAllGrade(),
                colorLayers = resetColorLayers
            )
            val newTracks = state.project.tracks.map {
                if (it.id == track.id) {
                    val clipsMutable = it.clips.toMutableList()
                    clipsMutable[clipIndex] = newClip
                    it.copy(clips = clipsMutable)
                } else {
                    it
                }
            }
            val newProject = state.project.copy(tracks = newTracks)
            timelineViewModel.updateStateWithoutHistory(newProject)
        }
        endAdjustmentDrag("All Adjustments")
    }
}
