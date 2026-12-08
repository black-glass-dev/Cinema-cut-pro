package com.example

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.diagnostics.CrashDiagnostics
import com.example.diagnostics.NativeTombstoneCandidate
import com.example.diagnostics.NativeTombstoneExport
import com.example.timeline.engine.preview.TimelinePreviewController
import com.example.timeline.engine.preview.PreviewResolution
import com.example.timeline.core.LayerSystemMode
import com.example.timeline.core.mainLayerTrack
import com.example.timeline.ui.NewProjectScreen
import com.example.timeline.ui.TimelineViewModel
import com.example.ui.ColorAdjustmentViewModel
import com.example.ui.ColorMatchViewModel
import com.example.ui.EditorTopBar
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.export.ExportScreen
import com.example.ui.home.HomeScreen
import com.example.ui.motion.CinemaMotion
import com.example.ui.scopes.ScopeViewModel
import com.example.ui.theme.CinemaColors
import kotlinx.coroutines.launch

private enum class AppRoute { HOME, CREATE_PROJECT, EDITOR }

private fun workflowDisplayName(mode: LayerSystemMode): String = when (mode) {
    LayerSystemMode.KINEMASTER -> "Easy Workflow"
    LayerSystemMode.NODE_VIDEO -> "Pro Workflow"
}

@Composable
private fun WorkflowLabel(mode: LayerSystemMode) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(workflowDisplayName(mode))
        if (mode == LayerSystemMode.NODE_VIDEO) {
            Text(
                "Still in Development",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
fun ChromaProApp() {
    val appContext = LocalContext.current.applicationContext
    CrashDiagnostics.initialize(appContext)
    var diagnosticReport by remember(appContext) { mutableStateOf(CrashDiagnostics.getReport(appContext)) }
    var showDiagnosticsDialog by remember(appContext) { mutableStateOf(CrashDiagnostics.hasReport(appContext)) }
    val diagnosticScope = rememberCoroutineScope()
    var showTraceLookupDialog by remember { mutableStateOf(false) }
    var showTraceConsentDialog by remember { mutableStateOf(false) }
    var traceLookupLoading by remember { mutableStateOf(false) }
    var traceLookupMessage by remember { mutableStateOf("") }
    var traceCandidates by remember { mutableStateOf<List<NativeTombstoneCandidate>>(emptyList()) }
    var selectedTraceCandidate by remember { mutableStateOf<NativeTombstoneCandidate?>(null) }
    var traceSaveStatus by remember { mutableStateOf<String?>(null) }
    val tombstoneDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val candidate = selectedTraceCandidate
        if (uri != null && candidate != null) {
            traceSaveStatus = "Saving user-selected tombstone document…"
            diagnosticScope.launch {
                val result = NativeTombstoneExport.saveRaw(appContext, candidate, uri)
                traceSaveStatus = if (result.saved) {
                    "${result.message} Bytes: ${result.byteCount}; SHA-256: ${result.sha256}."
                } else result.message
                android.widget.Toast.makeText(appContext, traceSaveStatus, android.widget.Toast.LENGTH_LONG).show()
                selectedTraceCandidate = null
            }
        } else {
            selectedTraceCandidate = null
            traceSaveStatus = "Save cancelled; no trace data was copied."
        }
    }
    LaunchedEffect(appContext) {
        CrashDiagnostics.refreshPendingExportExit(appContext)
        diagnosticReport = CrashDiagnostics.getReport(appContext)
        if (CrashDiagnostics.hasReport(appContext)) showDiagnosticsDialog = true
    }
    val timelineViewModel: TimelineViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = TimelineViewModel(appContext) as T
        }
    )
    val timelineUiState by timelineViewModel.uiState.collectAsState()
    val recentProjects by timelineViewModel.recentProjects.collectAsState()
    val isPlaying by timelineViewModel.isPlaying.collectAsState()

    val colorAdjustmentViewModel: ColorAdjustmentViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ColorAdjustmentViewModel(timelineViewModel) as T
        }
    )
    val colorMatchViewModel: ColorMatchViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ColorMatchViewModel(timelineViewModel, appContext) as T
        }
    )
    val scopeViewModel: ScopeViewModel = viewModel()
    val editorViewModel: EditorViewModel = viewModel()
    val previewSettings by editorViewModel.previewSettings.collectAsState()
    val timelinePreviewController = remember(appContext) { TimelinePreviewController(appContext) }
    val playbackPreferences = remember(appContext) {
        appContext.getSharedPreferences("playback_preferences", android.content.Context.MODE_PRIVATE)
    }
    LaunchedEffect(editorViewModel, playbackPreferences) {
        val savedResolution = playbackPreferences.getString("preview_resolution", PreviewResolution.P720.name)
        val resolution = runCatching { PreviewResolution.valueOf(savedResolution ?: PreviewResolution.P720.name) }
            .getOrDefault(PreviewResolution.P720)
        editorViewModel.updatePreviewResolution(resolution)
    }
    var playThroughGaps by remember(playbackPreferences) {
        mutableStateOf(playbackPreferences.getBoolean("play_through_gaps", true))
    }
    LaunchedEffect(timelinePreviewController, playThroughGaps) {
        timelinePreviewController.setPlayThroughGaps(playThroughGaps)
        playbackPreferences.edit().putBoolean("play_through_gaps", playThroughGaps).apply()
    }
    // Cold launches always start at Home instead of restoring the editor as the landing screen.
    var route by remember { mutableStateOf(AppRoute.HOME.name) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var pendingImportUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    var showImportChoiceDialog by remember { mutableStateOf(false) }
    var selectedImportTarget by remember { mutableStateOf("main") }
    val layerSystemPreferences = remember(appContext) {
        appContext.getSharedPreferences("layer_system_preferences", android.content.Context.MODE_PRIVATE)
    }
    var defaultLayerSystem by remember(layerSystemPreferences) {
        mutableStateOf(
            runCatching {
                LayerSystemMode.valueOf(layerSystemPreferences.getString("default_mode", "KINEMASTER") ?: "KINEMASTER")
            }.getOrDefault(LayerSystemMode.KINEMASTER)
        )
    }
    LaunchedEffect(defaultLayerSystem, layerSystemPreferences) {
        layerSystemPreferences.edit().putString("default_mode", defaultLayerSystem.name).apply()
    }
    val effectiveLayerSystem = timelineUiState.project.settings.layerSystemMode ?: defaultLayerSystem
    val mainLayerHasClips = timelineUiState.project.mainLayerTrack()
        ?.clips?.any { it.isEnabled } == true

    val importLaunchers = com.example.timeline.ui.rememberMediaImportLaunchers(
        onUrisPicked = { uris ->
            if (uris.isNotEmpty()) {
                if (effectiveLayerSystem == LayerSystemMode.NODE_VIDEO) {
                    timelineViewModel.handlePickedUris(
                        uris = uris,
                        placementMode = "layer",
                        onImportFailed = { message ->
                            android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_LONG).show()
                        }
                    )
                } else {
                    pendingImportUris = uris
                    selectedImportTarget = "main"
                    showImportChoiceDialog = true
                }
            }
        }
    )

    DisposableEffect(timelinePreviewController, editorViewModel, timelineViewModel) {
        timelinePreviewController.onPlayheadAdvanced = { frame ->
            editorViewModel.updatePlayheadFrame(frame)
            timelineViewModel.setPlaybackPlayheadFrame(frame)
        }
        onDispose {
            timelinePreviewController.onPlayheadAdvanced = null
            timelinePreviewController.release()
        }
    }

    LaunchedEffect(isPlaying, editorViewModel, timelineViewModel) {
        if (!isPlaying) timelineViewModel.setPlayheadFrame(editorViewModel.playheadFrame.value)
    }

    LaunchedEffect(route) {
        if (route == AppRoute.HOME.name) timelineViewModel.refreshRecentProjects()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, timelinePreviewController, timelineViewModel) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                timelinePreviewController.pause()
                timelineViewModel.pausePlay()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun returnHome() {
        timelineViewModel.pausePlay()
        timelineViewModel.forceAutosaveProject()
        route = AppRoute.HOME.name
    }

    BackHandler(enabled = showExportDialog || showSettingsDialog || showImportChoiceDialog || showDiagnosticsDialog || route != AppRoute.HOME.name) {
        when {
            showDiagnosticsDialog -> showDiagnosticsDialog = false
            showExportDialog -> showExportDialog = false
            showSettingsDialog -> showSettingsDialog = false
            showImportChoiceDialog -> { showImportChoiceDialog = false; pendingImportUris = emptyList() }
            route == AppRoute.EDITOR.name -> returnHome()
            else -> route = AppRoute.HOME.name
        }
    }

    val projectImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            timelineViewModel.importProject(uri) { error ->
                if (error == null) {
                    editorViewModel.updatePlayheadFrame(0L)
                    route = AppRoute.EDITOR.name
                } else {
                    homeError = error
                }
            }
        }
    }

    Scaffold(
        topBar = {
            AnimatedVisibility(
                visible = route == AppRoute.EDITOR.name,
                enter = fadeIn(tween(CinemaMotion.PANEL_MS, easing = CinemaMotion.StandardEasing)) +
                    slideInVertically(
                        animationSpec = tween(CinemaMotion.PANEL_MS, easing = CinemaMotion.StandardEasing),
                        initialOffsetY = { -it / 18 }
                    ),
                exit = fadeOut(tween(CinemaMotion.ROUTE_OUT_MS, easing = CinemaMotion.ExitEasing))
            ) {
                EditorTopBar(
                    settings = timelineUiState.project.settings,
                    onExportClick = { showExportDialog = true },
                    onImportClick = {
                        importLaunchers.anyLauncher.launch(
                            arrayOf("video/*", "image/*", "audio/*", com.example.timeline.media.MotionCamRawFormat.MIME_TYPE)
                        )
                    },
                    onSettingsClick = { showSettingsDialog = true },
                    onBack = ::returnHome
                )
            }
        },
        containerColor = CinemaColors.Page
    ) { padding ->
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                (fadeIn(tween(CinemaMotion.ROUTE_IN_MS, easing = CinemaMotion.StandardEasing)) +
                    scaleIn(
                        animationSpec = tween(CinemaMotion.ROUTE_IN_MS, easing = CinemaMotion.StandardEasing),
                        initialScale = 0.985f
                    ) + slideInVertically(
                        animationSpec = tween(CinemaMotion.ROUTE_IN_MS, easing = CinemaMotion.StandardEasing),
                        initialOffsetY = { it / 36 }
                    )) togetherWith
                    (fadeOut(tween(CinemaMotion.ROUTE_OUT_MS, easing = CinemaMotion.ExitEasing)) +
                        scaleOut(
                            animationSpec = tween(CinemaMotion.ROUTE_OUT_MS, easing = CinemaMotion.ExitEasing),
                            targetScale = 0.995f
                        ))
            },
            label = "cinema-app-route"
        ) { visibleRoute ->
        when (visibleRoute) {
            AppRoute.HOME.name -> HomeScreen(
                recentProjects = recentProjects,
                onCreateProject = { route = AppRoute.CREATE_PROJECT.name },
                onImportProject = { projectImportLauncher.launch(arrayOf("application/json", "*/*")) },
                onOpenProject = { projectId ->
                    timelineViewModel.openRecentProject(projectId) { opened ->
                        if (opened) {
                            editorViewModel.updatePlayheadFrame(0L)
                            route = AppRoute.EDITOR.name
                        } else {
                            homeError = "This project could not be opened. Its files may be damaged."
                        }
                    }
                },
                onSettings = { showSettingsDialog = true },
                modifier = Modifier.fillMaxSize().padding(padding)
            )

            AppRoute.CREATE_PROJECT.name -> NewProjectScreen(
                onCreateProject = { settings ->
                    timelineViewModel.createNewProject(settings)
                    editorViewModel.updatePlayheadFrame(0L)
                    route = AppRoute.EDITOR.name
                },
                onCancel = { route = AppRoute.HOME.name },
                modifier = Modifier.fillMaxSize().padding(padding)
            )

            else -> {
                var relinkAssetId by remember { mutableStateOf<String?>(null) }
                val relinkLauncher = rememberLauncherForActivityResult(
                    contract = com.example.timeline.media.MediaPickerContract.OpenMultiple
                ) { uris ->
                    relinkAssetId?.let { assetId ->
                        uris.firstOrNull()?.let { uri -> timelineViewModel.relinkMedia(assetId, uri) }
                    }
                    relinkAssetId = null
                }
                EditorScreen(
                    timelineViewModel = timelineViewModel,
                    colorAdjustmentViewModel = colorAdjustmentViewModel,
                    colorMatchViewModel = colorMatchViewModel,
                    scopeViewModel = scopeViewModel,
                    editorViewModel = editorViewModel,
                    timelinePreviewController = timelinePreviewController,
                    onRelinkRequest = { assetId ->
                        relinkAssetId = assetId
                        relinkLauncher.launch(arrayOf("*/*"))
                    },
                    modifier = Modifier.fillMaxSize().padding(padding)
                )
            }
        }
        }
    }

    if (showExportDialog && route == AppRoute.EDITOR.name) {
        ExportScreen(
            project = timelineUiState.project,
            onDismiss = { showExportDialog = false },
            onReanalyzeSources = timelineViewModel::reanalyzeUnverifiedVideoMetadata
        )
    }
    if (showSettingsDialog) {
        var durationDraft by remember(timelineUiState.project.id, showSettingsDialog) {
            mutableStateOf(timelineUiState.project.settings.defaultLayerDurationSeconds.coerceIn(0.25f, 15f))
        }
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Settings") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Play through timeline gaps", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "When on, playback shows black in empty timeline spaces and continues to the next clip.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(checked = playThroughGaps, onCheckedChange = { playThroughGaps = it })
                    }
                    if (route == AppRoute.EDITOR.name) {
                        androidx.compose.material3.HorizontalDivider()
                        Text("Preview resolution", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Lower settings generate smaller proxies for active video layers when auto-proxy is enabled; playback can use originals until generation finishes. " +
                                "Color Accurate mode and Original resolution use originals. Export always uses original media.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PreviewResolution.values().forEach { resolution ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    editorViewModel.updatePreviewResolution(resolution)
                                    playbackPreferences.edit().putString("preview_resolution", resolution.name).apply()
                                },
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = previewSettings.previewResolution == resolution,
                                    onClick = {
                                        editorViewModel.updatePreviewResolution(resolution)
                                        playbackPreferences.edit().putString("preview_resolution", resolution.name).apply()
                                    }
                                )
                                Text(resolution.displayName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (route == AppRoute.EDITOR.name) {
                        androidx.compose.material3.HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Snap timeline edits", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Align clips to nearby clip edges and the playhead while editing.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = timelineUiState.snapSettings.isSnappingEnabled,
                                onCheckedChange = { enabled ->
                                    timelineViewModel.updateSnapSettings(
                                        timelineUiState.snapSettings.copy(isSnappingEnabled = enabled)
                                    )
                                }
                            )
                        }
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Text("Default Layer System", style = MaterialTheme.typography.titleSmall)
                    LayerSystemMode.values().forEach { mode ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { defaultLayerSystem = mode },
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            RadioButton(selected = defaultLayerSystem == mode, onClick = { defaultLayerSystem = mode })
                            Column {
                                WorkflowLabel(mode)
                                Text(
                                    if (mode == LayerSystemMode.KINEMASTER) "Choose Main Layer or Layer after importing."
                                    else "Every selected item becomes a new Layer row, no choice dialog.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (route == AppRoute.EDITOR.name) {
                        androidx.compose.material3.HorizontalDivider()
                        Text("This Project", style = MaterialTheme.typography.titleSmall)
                        Text("Layer System", style = MaterialTheme.typography.labelMedium)
                        val projectMode = timelineUiState.project.settings.layerSystemMode
                        val projectChoices = listOf(null, LayerSystemMode.KINEMASTER, LayerSystemMode.NODE_VIDEO)
                        projectChoices.forEach { mode ->
                            val selected = projectMode == mode
                            val label = when (mode) {
                                null -> "Use app default (${workflowDisplayName(defaultLayerSystem)})" +
                                    if (defaultLayerSystem == LayerSystemMode.NODE_VIDEO) " · Still in Development" else ""
                                LayerSystemMode.KINEMASTER -> workflowDisplayName(LayerSystemMode.KINEMASTER)
                                LayerSystemMode.NODE_VIDEO -> workflowDisplayName(LayerSystemMode.NODE_VIDEO)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    timelineViewModel.updateProjectLayerPreferences(mode, durationDraft)
                                },
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected, onClick = {
                                    timelineViewModel.updateProjectLayerPreferences(mode, durationDraft)
                                })
                                if (mode == LayerSystemMode.NODE_VIDEO) {
                                    WorkflowLabel(mode)
                                } else {
                                    Text(label, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        Text("Default still-image layer length: ${String.format(java.util.Locale.US, "%.1f", durationDraft)}s")
                        Slider(
                            value = durationDraft,
                            onValueChange = { durationDraft = it },
                            valueRange = 0.25f..15f
                        )
                        if (timelineUiState.selectedClipId != null) {
                            TextButton(onClick = {
                                timelineViewModel.moveSelectedClipToMainLayer()
                            }) { Text("Move selected clip to Main Layer") }
                        }
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Text("Diagnostics", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "If the app closes during export or media import, open this report and copy it. No diagnostics are sent automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        diagnosticReport = CrashDiagnostics.getReport(appContext)
                        showSettingsDialog = false
                        showDiagnosticsDialog = true
                    }) { Text("View / copy crash diagnostics") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (route == AppRoute.EDITOR.name) {
                        timelineViewModel.updateProjectLayerPreferences(
                            timelineUiState.project.settings.layerSystemMode,
                            durationDraft
                        )
                    }
                    showSettingsDialog = false
                }) { Text("Done") }
            }
        )
    }
    if (showDiagnosticsDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticsDialog = false },
            title = { Text("Crash and import diagnostics") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
                ) {
                    Text(diagnosticReport, style = MaterialTheme.typography.bodySmall)
                    traceSaveStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        traceLookupLoading = true
                        traceLookupMessage = "Checking Android's retained process-exit history…"
                        traceCandidates = emptyList()
                        showTraceLookupDialog = true
                        diagnosticScope.launch {
                            val lookup = NativeTombstoneExport.findCorrelated(appContext)
                            traceCandidates = lookup.candidates
                            traceLookupMessage = lookup.message
                            traceLookupLoading = false
                        }
                    }) { Text("Find trace") }
                    TextButton(onClick = {
                    val clipboard = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("Cinema Cut Pro diagnostics", diagnosticReport)
                    )
                    android.widget.Toast.makeText(appContext, "Diagnostics copied to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                    }) { Text("Copy report") }
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        CrashDiagnostics.clearReport(appContext)
                        diagnosticReport = CrashDiagnostics.getReport(appContext)
                    }) { Text("Clear") }
                    TextButton(onClick = { showDiagnosticsDialog = false }) { Text("Close") }
                }
            }
        )
    }
    if (showTraceLookupDialog) {
        AlertDialog(
            onDismissRequest = { showTraceLookupDialog = false },
            title = { Text("Correlated native tombstones") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(if (traceLookupLoading) "Checking retained OS records…" else traceLookupMessage)
                    traceCandidates.forEach { candidate ->
                        androidx.compose.material3.HorizontalDivider()
                        Text("Signal: native process crash (OS reason)", style = MaterialTheme.typography.bodySmall)
                        Text("Process: ${candidate.processName} · PID ${candidate.pid}", style = MaterialTheme.typography.bodySmall)
                        Text("Exit time: ${candidate.displayTimeUtc()}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Signal number, abort message, crashing thread, modules, PCs/build IDs, and stack are not parsed from the protobuf in this summary.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row {
                            TextButton(onClick = {
                                val clipboard = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Redacted native crash summary", candidate.redactedSummary()))
                                android.widget.Toast.makeText(appContext, "Redacted summary copied", android.widget.Toast.LENGTH_SHORT).show()
                            }) { Text("Copy redacted summary") }
                            TextButton(onClick = {
                                selectedTraceCandidate = candidate
                                showTraceLookupDialog = false
                                showTraceConsentDialog = true
                            }) { Text("Save raw…") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTraceLookupDialog = false }) { Text("Close") } }
        )
    }
    if (showTraceConsentDialog && selectedTraceCandidate != null) {
        val candidate = selectedTraceCandidate!!
        AlertDialog(
            onDismissRequest = { showTraceConsentDialog = false; selectedTraceCandidate = null },
            title = { Text("Save raw native tombstone?") },
            text = {
                Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text("This is the correlated ${candidate.displayTimeUtc()} native-crash protobuf for ${candidate.processName} (PID ${candidate.pid}).")
                    Text("Raw tombstones may contain sensitive file paths, memory maps, module/build details, and device data. The file is binary protobuf, not UTF-8 text; this app will not parse, upload, or share it.")
                    Text("Review the destination in Android's Save As picker. Continue only if you consent to create this file.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showTraceConsentDialog = false
                    tombstoneDocumentLauncher.launch("CinemaCutPro-native-tombstone-${candidate.timestampMs}.pb")
                }) { Text("I consent · choose file") }
            },
            dismissButton = {
                TextButton(onClick = { showTraceConsentDialog = false; selectedTraceCandidate = null }) { Text("Cancel") }
            }
        )
    }
    if (showImportChoiceDialog && pendingImportUris.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = {
                showImportChoiceDialog = false
                pendingImportUris = emptyList()
            },
            title = { Text("Import selected media") },
            text = {
                Column {
                    Text("${pendingImportUris.size} item(s) selected. Import them as:", style = MaterialTheme.typography.bodyMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { selectedImportTarget = "main" },
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedImportTarget == "main", onClick = { selectedImportTarget = "main" })
                        Column {
                            Text("Import as Main Layer", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text("Adds items in selection order to the main sequence.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(enabled = mainLayerHasClips) {
                            if (mainLayerHasClips) selectedImportTarget = "layer"
                        },
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedImportTarget == "layer",
                            onClick = { if (mainLayerHasClips) selectedImportTarget = "layer" },
                            enabled = mainLayerHasClips
                        )
                        Column {
                            Text(
                                "Import as Layer",
                                color = if (mainLayerHasClips) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                            )
                            Text(
                                if (mainLayerHasClips) "Creates one new timeline row per selected item."
                                else "Add at least one clip as Main Layer first.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    timelineViewModel.handlePickedUris(
                        uris = pendingImportUris,
                        placementMode = selectedImportTarget,
                        onImportFailed = { message ->
                            android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_LONG).show()
                        }
                    )
                    pendingImportUris = emptyList()
                    showImportChoiceDialog = false
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingImportUris = emptyList()
                    showImportChoiceDialog = false
                }) { Text("Cancel") }
            }
        )
    }
    if (homeError != null) {
        AlertDialog(
            onDismissRequest = { homeError = null },
            title = { Text("Could not continue") },
            text = { Text(homeError.orEmpty()) },
            confirmButton = { TextButton(onClick = { homeError = null }) { Text("OK") } }
        )
    }
}
