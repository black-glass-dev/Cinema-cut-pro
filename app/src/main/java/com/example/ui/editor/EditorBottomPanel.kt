package com.example.ui.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.timeline.engine.preview.TimelinePreviewController
import com.example.timeline.ui.TimelineViewModel
import com.example.ui.ColorMatchViewModel
import com.example.ui.scopes.ScopeViewModel
import com.example.ui.motion.CinemaMotion

@Composable
fun EditorBottomPanel(
    selectedTab: String,
    timelineViewModel: TimelineViewModel,
    colorMatchViewModel: ColorMatchViewModel,
    scopeViewModel: ScopeViewModel,
    timelinePreviewController: TimelinePreviewController,
    editorViewModel: EditorViewModel,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = selectedTab,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                (fadeIn(tween(CinemaMotion.PANEL_MS, easing = CinemaMotion.StandardEasing)) +
                    slideInVertically(
                        tween(CinemaMotion.PANEL_MS, easing = CinemaMotion.StandardEasing)
                    ) { height -> height / 44 }) togetherWith
                    (fadeOut(tween(CinemaMotion.ROUTE_OUT_MS, easing = CinemaMotion.ExitEasing)) +
                        slideOutVertically(
                            tween(CinemaMotion.ROUTE_OUT_MS, easing = CinemaMotion.ExitEasing)
                        ) { height -> -height / 56 })
            },
            label = "editor-tool-panel"
        ) { visibleTab ->
            when (visibleTab) {
                "Color" -> com.example.ui.colorgrade.ProfessionalColorGradingScreen(
                    timelineViewModel = timelineViewModel,
                    colorMatchViewModel = colorMatchViewModel,
                    scopeViewModel = scopeViewModel,
                    previewController = timelinePreviewController,
                    editorViewModel = editorViewModel
                )
                else -> TimelineSection(
                    timelineViewModel = timelineViewModel,
                    editorViewModel = editorViewModel,
                    timelinePreviewController = timelinePreviewController
                )
            }
        }
    }
}
