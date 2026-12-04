package com.example.ui.motion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay

/** Shared motion language: brief, low-travel transitions with a quiet, controlled settle. */
object CinemaMotion {
    const val ROUTE_IN_MS = 280
    const val ROUTE_OUT_MS = 170
    const val PANEL_MS = 210
    const val ENTRANCE_FADE_MS = 240
    const val PRESS_MS = 150

    val StandardEasing = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)
    val ExitEasing = CubicBezierEasing(0.40f, 0.0f, 1.0f, 1.0f)
    val SoftOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.90f,
        stiffness = Spring.StiffnessMediumLow
    )
    val SoftFloatSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMediumLow
    )
}

/** A small staggered rise used for first-run/home content, not continuously updating UI. */
@Composable
fun CinemaEntrance(
    modifier: Modifier = Modifier,
    delayMillis: Long = 0L,
    enter: EnterTransition = fadeIn(
        animationSpec = tween(CinemaMotion.ENTRANCE_FADE_MS, easing = CinemaMotion.StandardEasing)
    ) + slideInVertically(
        animationSpec = CinemaMotion.SoftOffsetSpring,
        initialOffsetY = { height -> (height * 0.04f).toInt() }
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
        exit = fadeOut(
            animationSpec = tween(130, easing = CinemaMotion.ExitEasing)
        )
    ) {
        content()
    }
}
