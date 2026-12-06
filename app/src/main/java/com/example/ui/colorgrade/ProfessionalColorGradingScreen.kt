package com.example.ui.colorgrade

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.timeline.core.ClipType
import com.example.timeline.core.mainLayerTrack
import com.example.timeline.engine.GradingFrameResolver
import com.example.timeline.engine.preview.PreviewEngineType
import com.example.timeline.engine.preview.TimelinePreviewController
import com.example.timeline.ui.TimelineViewModel
import com.example.ui.ColorAdjustmentViewModel
import com.example.ui.ColorMatchViewModel
import com.example.ui.editor.EditorViewModel
import com.example.ui.scopes.ScopeViewModel
import java.util.Locale
import kotlin.math.ln

private val GradePanelBackground = Color(0xFF171B1C)
private val GradeSectionHeader = Color(0xFF3D4546)
private val GradeSectionBody = Color(0xFF242A2B)
private val GradeAccent = Color(0xFF3198FF)

/** A deliberately focused first grading workspace: Basic Adjustment only. */
@Composable
fun ProfessionalColorGradingScreen(
    timelineViewModel: TimelineViewModel,
    colorMatchViewModel: ColorMatchViewModel,
    scopeViewModel: ScopeViewModel,
    previewController: TimelinePreviewController,
    editorViewModel: EditorViewModel
) {
    @Suppress("UNUSED_VARIABLE") val retainedDependencies = colorMatchViewModel to scopeViewModel
    val colorViewModel: ColorAdjustmentViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                ColorAdjustmentViewModel(timelineViewModel) as T
        }
    )
    val uiState by timelineViewModel.uiState.collectAsState()
    val playheadFrame by timelineViewModel.playheadFrame.collectAsState()
    val isPlaying by timelineViewModel.isPlaying.collectAsState()

    val allClips = remember(uiState.project.tracks) { uiState.project.tracks.flatMap { it.clips } }
    val selectedItem = allClips.firstOrNull { it.id == uiState.selectedClipId }
    val selectedAdjustment = selectedItem?.takeIf { it.type == ClipType.ADJUSTMENT }
    val resolvedVideoClip = when {
        selectedAdjustment != null -> selectedAdjustment.metadata[ColorAdjustmentViewModel.BASIC_ADJUSTMENT_TARGET_KEY]
            ?.let { id -> allClips.firstOrNull { it.id == id && it.type != ClipType.ADJUSTMENT } }
            ?: GradingFrameResolver.resolve(uiState.project, playheadFrame)?.first
        selectedItem != null -> selectedItem.takeIf { it.type != ClipType.ADJUSTMENT }
        else -> GradingFrameResolver.resolve(uiState.project, playheadFrame)?.first
    }
    val targetClipId = resolvedVideoClip?.id
    val matchingLayer = remember(uiState.project.tracks, targetClipId) {
        targetClipId?.let { id ->
            allClips.firstOrNull {
                it.type == ClipType.ADJUSTMENT &&
                    it.metadata[ColorAdjustmentViewModel.BASIC_ADJUSTMENT_TARGET_KEY] == id
            }
        }
    }
    var editingAdjustmentId by remember(targetClipId) {
        mutableStateOf(selectedAdjustment?.id ?: matchingLayer?.id)
    }
    LaunchedEffect(selectedAdjustment?.id, matchingLayer?.id, targetClipId) {
        editingAdjustmentId = selectedAdjustment?.id ?: matchingLayer?.id
    }
    val editingAdjustment = allClips.firstOrNull { it.id == editingAdjustmentId && it.type == ClipType.ADJUSTMENT }
        ?: selectedAdjustment
        ?: matchingLayer
    val mainLayer = uiState.project.mainLayerTrack()
    val hasMainLayerContent = mainLayer?.clips?.any { it.isEnabled && it.type != ClipType.ADJUSTMENT } == true
    val canGrade = resolvedVideoClip != null && hasMainLayerContent
    val currentParams = editingAdjustment?.adjustments?.params ?: VideoAdjustmentParams.default()

    var showBefore by remember { mutableStateOf(false) }
    var blockedByMainLayer by remember { mutableStateOf(false) }
    var expandedSections by remember {
        mutableStateOf(mapOf("Basic Correction" to true, "White Balance" to true, "Tone" to true))
    }
    var gestureOpen by remember { mutableStateOf(false) }

    // Keep the existing color-accurate preview behavior while rebuilding the grading controls.
    val engineType by previewController.engineTypeFlow.collectAsState()
    val engineToRestore = remember(previewController) {
        previewController.engineTypeToRestoreAfterTemporaryPreview()
    }
    val activeAsset = resolvedVideoClip?.let { clip ->
        uiState.project.mediaAssets.firstOrNull { it.assetId == clip.mediaId }
    }
    val isMotionCamRaw = activeAsset?.let { com.example.timeline.media.MotionCamRawFormat.isMcrawAsset(it) } == true
    val needsMedia3ForLiveGrade = remember(engineToRestore, isMotionCamRaw) {
        com.example.timeline.engine.preview.requiresMedia3ForLiveGrade(engineToRestore, isMotionCamRaw)
    }
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    DisposableEffect(previewController, engineToRestore, needsMedia3ForLiveGrade) {
        previewController.setColorGradingPreviewActive(true)
        if (needsMedia3ForLiveGrade) {
            previewController.setEngineType(PreviewEngineType.MEDIA3_FALLBACK)
            if (latestIsPlaying) previewController.play()
        }
        onDispose {
            previewController.setColorGradeBypassed(false)
            if (needsMedia3ForLiveGrade &&
                previewController.engineTypeFlow.value == PreviewEngineType.MEDIA3_FALLBACK &&
                engineToRestore != PreviewEngineType.MEDIA3_FALLBACK
            ) {
                previewController.setEngineType(engineToRestore)
                if (latestIsPlaying) previewController.play()
            }
            previewController.setColorGradingPreviewActive(false)
        }
    }
    LaunchedEffect(engineType) {
        if (needsMedia3ForLiveGrade && engineType != PreviewEngineType.MEDIA3_FALLBACK) {
            previewController.setEngineType(PreviewEngineType.MEDIA3_FALLBACK)
            if (isPlaying) previewController.play()
        }
    }
    LaunchedEffect(showBefore) { previewController.setColorGradeBypassed(showBefore) }

    fun readValue(parameterId: String): Float = when (parameterId) {
        "saturation" -> currentParams.saturation - 1f
        "sharpness" -> currentParams.sharpness
        "temperature" -> currentParams.temperature
        "tint" -> currentParams.tint
        "exposureStops" -> currentParams.exposureStops
        "gamma" -> {
            val gamma = ((currentParams.gamma.x + currentParams.gamma.y + currentParams.gamma.z) / 3f)
                .coerceAtLeast(0.0001f)
            (ln(gamma.toDouble()) / ln(2.0)).toFloat().coerceIn(-1f, 1f)
        }
        "contrast" -> currentParams.contrast
        "highlights" -> currentParams.highlights
        "shadows" -> currentParams.shadows
        "whites" -> currentParams.whites
        "blacks" -> currentParams.blacks
        else -> 0f
    }

    fun applyValue(parameterId: String, value: Float, reset: Boolean = false) {
        val current = readValue(parameterId)
        if (kotlin.math.abs(current - value) < 0.0001f) return
        if (!canGrade) {
            blockedByMainLayer = true
            return
        }
        val ownsGesture = !gestureOpen
        if (ownsGesture) colorViewModel.beginAdjustmentDrag(targetClipId)
        val layer = editingAdjustment
            ?: colorViewModel.ensureBasicAdjustmentLayer(targetClipId.orEmpty())
        if (layer == null) {
            blockedByMainLayer = true
            if (ownsGesture) colorViewModel.endAdjustmentDrag("Basic Adjustment")
            return
        }
        editingAdjustmentId = layer.id
        if (reset) {
            colorViewModel.resetAdjustmentLayerParamLive(layer.id, parameterId)
        } else {
            val storedValue = if (parameterId == "saturation") value + 1f else value
            colorViewModel.updateAdjustmentLayerParamLive(layer.id, parameterId, storedValue)
        }
        blockedByMainLayer = false
        if (ownsGesture) colorViewModel.endAdjustmentDrag("Basic Adjustment · $parameterId")
    }

    fun beginSliderGesture() {
        if (!gestureOpen) {
            colorViewModel.beginAdjustmentDrag(targetClipId)
            gestureOpen = true
        }
    }
    fun finishSliderGesture(label: String) {
        if (gestureOpen) {
            colorViewModel.endAdjustmentDrag("Basic Adjustment · $label")
            gestureOpen = false
        }
    }
    fun leaveGradeEditor() {
        finishSliderGesture("Basic Adjustment")
        timelineViewModel.selectClip(null)
        editorViewModel.setEditorTab("Timeline")
    }

    Column(
        modifier = Modifier.fillMaxSize().background(GradePanelBackground)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectedAdjustment != null) {
                IconButton(onClick = { leaveGradeEditor() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to timeline", tint = Color.White)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "BASIC ADJUSTMENT",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    editingAdjustment?.name ?: resolvedVideoClip?.name ?: "Select a video layer",
                    color = Color(0xFF9AA4A5),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                if (editingAdjustment != null) "LAYER" else "AUTO-LAYER",
                modifier = Modifier
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color(0xFF20364A))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                color = GradeAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2A3031))
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            showBefore = true
                            tryAwaitRelease()
                            showBefore = false
                        })
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("HOLD · BEFORE", color = Color(0xFFE3E8E8), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        androidx.compose.material3.HorizontalDivider(color = Color(0xFF394142), thickness = 1.dp)

        if (isMotionCamRaw) {
            Text(
                "Color changes preview from the original RAW source for accuracy.",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color(0xFFF0C674),
                fontSize = 12.sp
            )
        }

        if (blockedByMainLayer || !canGrade) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF26353B)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Main Layer needed", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Add at least one clip to the Main Layer first. Your first color change will then create a matching Adjustment Layer above the video tracks.",
                        color = Color(0xFFB7C2C4),
                        fontSize = 12.sp
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AdjustmentSection(
                title = "Basic Correction",
                subtitle = "Color intensity and detail",
                expanded = expandedSections["Basic Correction"] == true,
                onToggle = { expandedSections = expandedSections + ("Basic Correction" to !(expandedSections["Basic Correction"] == true)) }
            ) {
                GradeSlider(
                    label = "Saturation", value = readValue("saturation"), range = -1f..1f,
                    valueText = { String.format(Locale.US, "%+.2f", it) },
                    onChange = { applyValue("saturation", it) }, onReset = { applyValue("saturation", 0f, reset = true) },
                    onStart = ::beginSliderGesture, onEnd = { finishSliderGesture("Saturation") }
                )
                GradeSlider(
                    label = "Sharpen", value = readValue("sharpness"), range = 0f..1f,
                    valueText = { String.format(Locale.US, "%.2f", it) },
                    onChange = { applyValue("sharpness", it) }, onReset = { applyValue("sharpness", 0f, reset = true) },
                    onStart = ::beginSliderGesture, onEnd = { finishSliderGesture("Sharpen") }
                )
            }
            AdjustmentSection(
                title = "White Balance",
                subtitle = "Temperature and tint",
                expanded = expandedSections["White Balance"] == true,
                onToggle = { expandedSections = expandedSections + ("White Balance" to !(expandedSections["White Balance"] == true)) }
            ) {
                GradeSlider("Temperature", readValue("temperature"), -1f..1f,
                    { String.format(Locale.US, "%+.2f", it) },
                    { applyValue("temperature", it) }, { applyValue("temperature", 0f, reset = true) },
                    ::beginSliderGesture, { finishSliderGesture("Temperature") })
                GradeSlider("Tint", readValue("tint"), -1f..1f,
                    { String.format(Locale.US, "%+.2f", it) },
                    { applyValue("tint", it) }, { applyValue("tint", 0f, reset = true) },
                    ::beginSliderGesture, { finishSliderGesture("Tint") })
            }
            AdjustmentSection(
                title = "Tone",
                subtitle = "Shape the light from shadows to highlights",
                expanded = expandedSections["Tone"] == true,
                onToggle = { expandedSections = expandedSections + ("Tone" to !(expandedSections["Tone"] == true)) }
            ) {
                listOf(
                    Triple("Exposure", "exposureStops", -5f..5f),
                    Triple("Gamma", "gamma", -1f..1f),
                    Triple("Contrast", "contrast", -1f..1f),
                    Triple("Highlights", "highlights", -1f..1f),
                    Triple("Shadows", "shadows", -1f..1f),
                    Triple("Whites", "whites", -1f..1f),
                    Triple("Blacks", "blacks", -1f..1f)
                ).forEach { (label, parameter, range) ->
                    val neutral = 0f
                    GradeSlider(
                        label = label,
                        value = readValue(parameter),
                        range = range,
                        valueText = { String.format(Locale.US, "%+.2f", it) },
                        onChange = { applyValue(parameter, it) },
                        onReset = { applyValue(parameter, neutral, reset = true) },
                        onStart = ::beginSliderGesture,
                        onEnd = { finishSliderGesture(label) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdjustmentSection(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(GradeSectionBody)
            .animateContentSize(tween(220))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GradeSectionHeader)
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color(0xFFC0C9CA), fontSize = 10.sp)
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = Color.White
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) { content() }
        }
    }
}

@Composable
private fun GradeSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: (Float) -> String,
    onChange: (Float) -> Unit,
    onReset: () -> Unit,
    onStart: () -> Unit,
    onEnd: () -> Unit
) {
    ColorControlSlider(
        label = label,
        value = value,
        range = range,
        onValueChange = onChange,
        onReset = onReset,
        onDragStart = onStart,
        onDragEnd = onEnd,
        valueFormatter = valueText,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF282F30))
            .padding(horizontal = 11.dp, vertical = 7.dp)
    )
}
