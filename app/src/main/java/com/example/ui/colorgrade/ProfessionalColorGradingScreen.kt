package com.example.ui.colorgrade

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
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

private val GradePanelBackground = Color(0xFF08090B)
private val GradeAccent = Color(0xFF0A84FF)

/** A deliberately focused first grading workspace: Basic Adjustment only. */
internal const val DEFAULT_COLOR_GRADE_TAB = 1
internal val COLOR_GRADE_TABS = listOf("Transform", "Basic", "Curves", "Wheels", "HSL", "LUT", "Balance", "Effects", "Scopes")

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
    val engineType by previewController.engineTypeFlow.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(DEFAULT_COLOR_GRADE_TAB) }
    val precisionTier by com.example.model.adjustments.engine.AdjustmentShaderProgram.latestPrecisionTier.collectAsState()
    val previewMetricsFlow = remember(previewController, engineType) {
        (previewController.previewEngine as? com.example.timeline.engine.preview.Media3FallbackPreviewEngine)?.playbackMetrics
            ?: kotlinx.coroutines.flow.MutableStateFlow(com.example.timeline.engine.preview.PreviewPlaybackMetrics())
    }
    val previewMetrics by previewMetricsFlow.collectAsState()
    val diagnosticContext = LocalContext.current
    var showBefore by remember { mutableStateOf(false) }
    var blockedByMainLayer by remember { mutableStateOf(false) }
    var expandedSections by remember {
        mutableStateOf(mapOf("Basic Correction" to true, "White Balance" to true, "Tone" to true))
    }
    var gestureOpen by remember { mutableStateOf(false) }
    var colorMathMenuExpanded by remember { mutableStateOf(false) }
    val systemAnimationsEnabled = rememberSystemAnimationsEnabled()

    // Keep the existing color-accurate preview behavior while rebuilding the grading controls.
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

    fun applyParamsChange(label: String, commitUndo: Boolean = true, updater: (VideoAdjustmentParams) -> VideoAdjustmentParams) {
        if (!canGrade) { blockedByMainLayer = true; return }
        val ownsGesture = commitUndo && !gestureOpen
        if (ownsGesture) colorViewModel.beginAdjustmentDrag(targetClipId)
        val layer = editingAdjustment ?: colorViewModel.ensureBasicAdjustmentLayer(targetClipId.orEmpty())
        if (layer == null) {
            blockedByMainLayer = true
            if (ownsGesture) colorViewModel.endAdjustmentDrag(label)
            return
        }
        editingAdjustmentId = layer.id
        colorViewModel.updateAdjustmentLayerParamsLive(layer.id, updater)
        blockedByMainLayer = false
        if (ownsGesture) colorViewModel.endAdjustmentDrag(label)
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
        val tabNames = COLOR_GRADE_TABS
        val shaderError by com.example.model.adjustments.engine.AdjustmentShaderProgram.lastShaderError.collectAsState()
        val fallbackEngine = engineType == PreviewEngineType.VLC_NATIVE || engineType == PreviewEngineType.FFMPEG_NATIVE
        val statusLabel = when {
            fallbackEngine -> "CPU"
            precisionTier == com.example.model.adjustments.engine.AdjustmentShaderProgram.PrecisionTier.FP32 -> "RT FP32"
            precisionTier == com.example.model.adjustments.engine.AdjustmentShaderProgram.PrecisionTier.FP16 -> "RT FP16"
            precisionTier == com.example.model.adjustments.engine.AdjustmentShaderProgram.PrecisionTier.UNKNOWN -> "RT ?"
            else -> "RT 8-bit"
        }
        val statusColor = when (statusLabel) { "RT FP32" -> Color(0xFF30D158); "RT FP16" -> Color(0xFF0A84FF); else -> Color(0xFFFFD60A) }
        val compareScale by animateFloatAsState(if (showBefore) 0.94f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "compare-press-scale")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selectedAdjustment != null) {
                Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).clickable { leaveGradeEditor() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to timeline", tint = Color(0xFF949CAB), modifier = Modifier.size(16.dp))
                }
            }
            Text(tabNames.getOrElse(selectedTab) { "Basic" }, color = Color(0xFFF2F4F8), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                editingAdjustment?.name ?: resolvedVideoClip?.name ?: "No clip",
                Modifier.weight(1f), color = Color(0xFF949CAB), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF171A20)).padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(4.dp).clip(RoundedCornerShape(50)).background(statusColor))
                Text(statusLabel, color = statusColor, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
            }
            if (resolvedVideoClip != null) {
                val mathVersion = resolvedVideoClip.adjustments.params.colorMathVersion
                Box {
                    Text(
                        "Math v$mathVersion",
                        Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF171A20))
                            .clickable { colorMathMenuExpanded = true }
                            .heightIn(min = 40.dp).padding(horizontal = 7.dp, vertical = 5.dp),
                        color = if (mathVersion >= VideoAdjustmentParams.CURRENT_COLOR_MATH_VERSION) Color(0xFF78D9A2) else Color(0xFFFFD60A),
                        fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                    )
                    DropdownMenu(expanded = colorMathMenuExpanded, onDismissRequest = { colorMathMenuExpanded = false }) {
                        (1..VideoAdjustmentParams.CURRENT_COLOR_MATH_VERSION).forEach { version ->
                            val label = when (version) {
                                1 -> "Legacy v1 · original response"
                                2 -> "v2 · balanced white balance"
                                else -> "v3 · linear-light CPU exposure"
                            }
                            DropdownMenuItem(
                                text = { Text(label, color = Color(0xFFE7ECF4), fontSize = 12.sp) },
                                onClick = {
                                    colorMathMenuExpanded = false
                                    colorViewModel.setColorMathVersionForClip(resolvedVideoClip.id, version)
                                }
                            )
                        }
                    }
                }
            }
            Text(
                "Diag",
                Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF171A20))
                    .clickable {
                        val metrics = previewMetrics
                        val report = "Preview diagnostics\nengine=${engineType.name}\n" +
                            "gradeUpdates=${metrics.gradeParameterUpdates} redundantGradesSuppressed=${metrics.redundantGradeUpdatesSuppressed} seeks=${metrics.previewSeeks} " +
                            "prepares=${metrics.previewPrepares} firstFrames=${metrics.firstFrameCallbacks} " +
                            "effectInstalls=${metrics.effectGraphInstalls} playerViews=${metrics.playerViewAttachments} " +
                            "playerViewReleases=${metrics.playerViewReleases}\n" +
                            "errorPresent=${!previewController.previewEngine.currentError.value.isNullOrBlank()}"
                        val clipboard = diagnosticContext.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Preview diagnostics", report.take(1200)))
                        android.widget.Toast.makeText(diagnosticContext, "Preview diagnostics copied", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .heightIn(min = 40.dp).padding(horizontal = 7.dp, vertical = 5.dp),
                color = Color(0xFF9BA7BA), fontSize = 9.sp, maxLines = 1
            )
            Box(
                Modifier.graphicsLayer { scaleX = compareScale; scaleY = compareScale }
                    .clip(RoundedCornerShape(5.dp)).background(if (showBefore) Color(0xFF253243) else Color(0xFF171A20))
                    .pointerInput(Unit) { detectTapGestures(onPress = { showBefore = true; tryAwaitRelease(); showBefore = false }) }
                    .padding(horizontal = 7.dp, vertical = 4.dp), contentAlignment = Alignment.Center
            ) { Text("B/A", color = Color(0xFFDCEBFF), fontSize = 9.sp, fontWeight = FontWeight.SemiBold) }
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).clickable { colorViewModel.resetAllAdjustments() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset adjustments", tint = Color(0xFF949CAB), modifier = Modifier.size(15.dp))
            }
        }
        if (fallbackEngine) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 24.dp).background(Color(0xFF211B0D)).padding(horizontal = 9.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Live GPU off (${engineType.name})", color = Color(0xFFFFD60A), fontSize = 9.sp, maxLines = 1)
                if (!shaderError.isNullOrBlank()) Text(shaderError.orEmpty(), Modifier.weight(1f), color = Color(0xFFB7A66D), fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else Spacer(Modifier.weight(1f))
                Text("Retry GPU", Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF352A13)).clickable {
                    previewController.setEngineType(PreviewEngineType.MEDIA3_FALLBACK)
                    if (isPlaying) previewController.play()
                }.padding(horizontal = 6.dp, vertical = 3.dp), color = Color(0xFFFFD60A), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        ColorPageTabs(selectedTab, { selectedTab = it }, tabNames, modifier = Modifier.fillMaxWidth())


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

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                if (!systemAnimationsEnabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(initialOffsetX = { it * direction / 12 }, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) + fadeIn(tween(140))) togetherWith
                        (slideOutHorizontally(targetOffsetX = { -it * direction / 12 }, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) + fadeOut(tween(110)))
                }
            },
            label = "color-tab-content",
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { tab ->
        if (tab == 1) Column(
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
        } else {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                when (tab) {
                    0 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        ColorTransformPanel(currentParams, activeAsset?.metadata?.videoStreams?.firstOrNull(), precisionTier,
                            onUpdateParams = { label, updater -> applyParamsChange(label, updater = updater) },
                            onStartGesture = ::beginSliderGesture, onEndGesture = ::finishSliderGesture,
                            onOpenLutTab = { selectedTab = 5 }, engineType = engineType,
                            onRetryGpuPreview = { previewController.setEngineType(PreviewEngineType.MEDIA3_FALLBACK) })
                    }
                    2 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        CurvesPanel(currentParams.curves, { curves -> applyParamsChange("Curves") { it.copy(curves = curves) } }, ::beginSliderGesture, { finishSliderGesture("Curves") })
                    }
                    3 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        val gradeParams = com.example.model.colorgrade.ColorGradeParams(
                            lift = com.example.model.colorgrade.ColorWheelParams(currentParams.lift.x,currentParams.lift.y,currentParams.lift.z),
                            gamma = com.example.model.colorgrade.ColorWheelParams(currentParams.gamma.x-1f,currentParams.gamma.y-1f,currentParams.gamma.z-1f),
                            gain = com.example.model.colorgrade.ColorWheelParams(currentParams.gain.x-1f,currentParams.gain.y-1f,currentParams.gain.z-1f),
                            offset = com.example.model.colorgrade.ColorWheelParams(currentParams.offsetWheel.x,currentParams.offsetWheel.y,currentParams.offsetWheel.z))
                        PrimaryWheelsPanel(gradeParams, { updated -> applyParamsChange("Color Wheels") { p -> p.copy(
                            lift=com.example.model.adjustments.Vector3(updated.lift.r,updated.lift.g,updated.lift.b),
                            gamma=com.example.model.adjustments.Vector3(updated.gamma.r+1f,updated.gamma.g+1f,updated.gamma.b+1f),
                            gain=com.example.model.adjustments.Vector3(updated.gain.r+1f,updated.gain.g+1f,updated.gain.b+1f),
                            offsetWheel=com.example.model.adjustments.Vector3(updated.offset.r,updated.offset.g,updated.offset.b)) } }, ::beginSliderGesture, { finishSliderGesture("Color Wheels") })
                    }
                    4 -> HslGradeTab(currentParams, { label, updater -> applyParamsChange(label, updater = updater) }, ::beginSliderGesture, ::finishSliderGesture)
                    5 -> LutGradeTab(currentParams, { label, updater -> applyParamsChange(label, updater = updater) }, ::beginSliderGesture, ::finishSliderGesture, engineType, { previewController.setEngineType(PreviewEngineType.MEDIA3_FALLBACK) })
                    6 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        BalanceGradeTab(
                            params = currentParams,
                            update = { label, updater -> applyParamsChange(label, updater = updater) },
                            start = ::beginSliderGesture,
                            end = ::finishSliderGesture
                        )
                    }
                    7 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        EffectsGradeTab(
                            params = currentParams,
                            update = { label, updater -> applyParamsChange(label, updater = updater) },
                            start = ::beginSliderGesture,
                            end = ::finishSliderGesture
                        )
                    }
                    8 -> {
                        val data by scopeViewModel.scopeData.collectAsState()
                        val analyzing by scopeViewModel.isAnalyzing.collectAsState()
                        ScopesPanel(data, analyzing, onClose = { selectedTab = 1 }, modifier = Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HslGradeTab(
    params: VideoAdjustmentParams,
    update: (String, (VideoAdjustmentParams) -> VideoAdjustmentParams) -> Unit,
    start: () -> Unit,
    end: (String) -> Unit
) {
    var band by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Magenta")
    val swatches = listOf(Color(0xFFFF5656), Color(0xFFFF9D52), Color(0xFFFFD54F), Color(0xFF58D68D), Color(0xFF54DCE5), Color(0xFF5796FF), Color(0xFFB37BFF), Color(0xFFF178CE))
    val hue = params.hslHue?.copyOf() ?: FloatArray(8)
    val saturation = params.hslSat?.copyOf() ?: FloatArray(8)
    val luminance = params.hslLum?.copyOf() ?: FloatArray(8)
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ColorSectionCard("HSL color bands", "Select a color family, then adjust its hue, saturation and luminance") {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                labels.forEachIndexed { index, label ->
                    androidx.compose.material3.FilterChip(
                        selected = band == index,
                        onClick = { band = index },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        leadingIcon = { androidx.compose.foundation.layout.Box(Modifier.size(8.dp).background(swatches[index], RoundedCornerShape(50))) },
                        modifier = Modifier.heightIn(min = 40.dp)
                    )
                }
            }
        }
        ColorSectionCard("${labels[band]} band", "HSL math v${params.hslMathVersion} · adjustments affect the selected hue range") {
            GradeParamSlider(
                "Hue shift", hue[band], -1f..1f, start,
                { value -> update("${labels[band]} Hue") { p -> val values = p.hslHue?.copyOf() ?: FloatArray(8); values[band] = value; p.copy(hslHue = values) } },
                { end("${labels[band]} Hue") },
                { update("${labels[band]} Hue reset") { p -> val values = p.hslHue?.copyOf() ?: FloatArray(8); values[band] = 0f; p.copy(hslHue = values) } }
            )
            GradeParamSlider(
                "Saturation", saturation[band], -1f..1f, start,
                { value -> update("${labels[band]} Saturation") { p -> val values = p.hslSat?.copyOf() ?: FloatArray(8); values[band] = value; p.copy(hslSat = values) } },
                { end("${labels[band]} Saturation") },
                { update("${labels[band]} Saturation reset") { p -> val values = p.hslSat?.copyOf() ?: FloatArray(8); values[band] = 0f; p.copy(hslSat = values) } }
            )
            GradeParamSlider(
                "Luminance", luminance[band], -1f..1f, start,
                { value -> update("${labels[band]} Luminance") { p -> val values = p.hslLum?.copyOf() ?: FloatArray(8); values[band] = value; p.copy(hslLum = values) } },
                { end("${labels[band]} Luminance") },
                { update("${labels[band]} Luminance reset") { p -> val values = p.hslLum?.copyOf() ?: FloatArray(8); values[band] = 0f; p.copy(hslLum = values) } }
            )
        }
        val qualifier = com.example.model.colorgrade.HslQualifierParams(
            enabled = params.qualEnabled, hueCenter = params.qualHueCenter, hueWidth = params.qualHueWidth,
            hueFeather = params.qualHueFeather, saturationMin = params.qualSatMin, saturationMax = params.qualSatMax,
            saturationFeather = params.qualSatFeather, luminanceMin = params.qualLumMin, luminanceMax = params.qualLumMax,
            luminanceFeather = params.qualLumFeather, invertMask = params.qualInvert, showMatte = params.qualShowMatte,
            hueShift = params.qualHueShift, saturation = params.qualSat, luminance = params.qualLum,
            contrast = params.qualContrast, temperature = params.qualTemp, tint = params.qualTint
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            HslPanel(qualifier, { value -> update("HSL Qualifier") { p -> p.copy(
                qualEnabled = value.enabled, qualHueCenter = value.hueCenter, qualHueWidth = value.hueWidth,
                qualHueFeather = value.hueFeather, qualSatMin = value.saturationMin, qualSatMax = value.saturationMax,
                qualSatFeather = value.saturationFeather, qualLumMin = value.luminanceMin, qualLumMax = value.luminanceMax,
                qualLumFeather = value.luminanceFeather, qualInvert = value.invertMask, qualShowMatte = value.showMatte,
                qualHueShift = value.hueShift, qualSat = value.saturation, qualLum = value.luminance,
                qualContrast = value.contrast, qualTemp = value.temperature, qualTint = value.tint
            ) } }, start, { end("HSL Qualifier") })
        }
    }
}

@Composable
private fun LutGradeTab(
    params: VideoAdjustmentParams,
    update: (String, (VideoAdjustmentParams) -> VideoAdjustmentParams) -> Unit,
    start: () -> Unit,
    end: (String) -> Unit,
    engineType: PreviewEngineType = PreviewEngineType.MEDIA3_FALLBACK,
    onRetryGpuPreview: () -> Unit = {}
) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        LutPanel(
            selectedLutId = params.lutId,
            intensity = params.lutIntensity,
            onLutSelected = { id -> update("LUT Selection") { it.copy(lutId = id) } },
            onIntensityChanged = { value -> start(); update("LUT Intensity") { it.copy(lutIntensity = value) } },
            onIntensityChangeFinished = { end("LUT Intensity") },
            modifier = Modifier.fillMaxSize(),
            engineType = engineType,
            inputLogProfile = params.inputLogProfile,
            onRetryGpuPreview = onRetryGpuPreview
        )
    }
}

@Composable
private fun GradeParamSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,start:()->Unit,change:(Float)->Unit,end:()->Unit,reset:()->Unit = {}) {
    ColorControlSlider(label,value,range,change,reset,{start()},{end()},modifier=Modifier.fillMaxWidth().padding(horizontal=10.dp, vertical=4.dp))
}

@Composable
private fun AdjustmentSection(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "inspector-chevron")
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(7.dp)).background(Color(0xFF101216))
            .border(0.5.dp, Color(0xFF232832), RoundedCornerShape(7.dp))
            .animateContentSize(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).clickable(onClick = onToggle).padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title.uppercase(Locale.US), color = Color(0xFF8B94A3), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, maxLines = 1)
                Text(subtitle, color = Color(0xFF606876), fontSize = 8.sp, maxLines = 1)
            }
            Icon(Icons.Default.ExpandMore, contentDescription = if (expanded) "Collapse $title" else "Expand $title", tint = Color(0xFF7E8796), modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotation })
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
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
        modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 2.dp)
    )
}
