package com.example.timeline.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

@Composable
fun TimelinePlayheadView(
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false
) {
    val pulse = if (isPlaying) PlayheadPulse() else 0f
    Canvas(
        modifier = modifier
            .width(20.dp)
            .fillMaxHeight()
            .offset(x = (-10).dp)
    ) {
        val w = size.width
        val h = size.height
        val centerX = w / 2f
        
        // Vertical line
        drawLine(
            color = TimelineDesignTokens.Accent,
            start = Offset(centerX, 0f),
            end = Offset(centerX, h),
            strokeWidth = 3f
        )
        
        // A subtle breathing halo anchors the red playhead only during playback.
        if (isPlaying) {
            drawCircle(
                color = TimelineDesignTokens.Accent.copy(alpha = 0.16f + pulse * 0.1f),
                radius = 7f + pulse * 3f,
                center = Offset(centerX, 12f)
            )
        }

        // Cap
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, 15f)
            lineTo(centerX, 25f)
            lineTo(0f, 15f)
            close()
        }
        drawPath(path, TimelineDesignTokens.Accent)
    }
}

@Composable
private fun PlayheadPulse(): Float {
    val transition = rememberInfiniteTransition(label = "playhead-pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 920, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "playhead-glow"
    )
    return pulse
}
