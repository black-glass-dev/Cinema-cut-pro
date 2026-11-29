package com.example.ui.motion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

/** Shared, restrained motion timings for the editor: quick response, soft settle, no showy overshoot. */
object CinemaMotion {
    const val ROUTE_IN_MS = 300
    const val ROUTE_OUT_MS = 190
    const val PANEL_MS = 240
    const val ENTRANCE_FADE_MS = 260
}

/** A small staggered rise used for first-run/home content, not for continuously updating UI. */
@Composable
fun CinemaEntrance(
    modifier: Modifier = Modifier,
    delayMillis: Long = 0L,
    enter: EnterTransition = fadeIn(tween(CinemaMotion.ENTRANCE_FADE_MS)) +
        slideInVertically(
            animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
            initialOffsetY = { height -> (height * 0.055f).toInt() }
        ),
    content: @Composable androidx.compose.animation.AnimatedVisibilityScope.() -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0) delay(delayMillis)
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = enter,
        exit = fadeOut(tween(120))
    ) {
        content()
    }
}
