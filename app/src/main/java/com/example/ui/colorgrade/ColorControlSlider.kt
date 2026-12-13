package com.example.ui.colorgrade

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun sliderVisualValue(dragging: Boolean, dragValue: Float, modelValue: Float): Float =
    if (dragging) dragValue else modelValue

@Composable
fun ColorControlSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
    valueFormatter: ((Float) -> String)? = null
) {
    var dragging by remember { mutableStateOf(false) }
    var modified by remember(label) { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(value) }
    val haptics = LocalHapticFeedback.current
    val systemAnimationsEnabled = rememberSystemAnimationsEnabled()
    val latestValue = rememberUpdatedState(value)
    val latestRange = rememberUpdatedState(range)
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val latestOnReset = rememberUpdatedState(onReset)
    val latestOnDragStart = rememberUpdatedState(onDragStart)
    val latestOnDragEnd = rememberUpdatedState(onDragEnd)
    val latestFormatter = rememberUpdatedState(valueFormatter)
    val trackHeight by animateDpAsState(
        if (dragging) 5.dp else 3.dp,
        if (systemAnimationsEnabled) spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow) else snap(),
        label = "slider-track-height"
    )
    val thumbSize by animateDpAsState(
        if (dragging) 14.dp else 11.dp,
        if (systemAnimationsEnabled) spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow) else snap(),
        label = "slider-thumb-size"
    )
    val span = (range.endInclusive - range.start).coerceAtLeast(0.000001f)
    val visualValue = sliderVisualValue(dragging, dragValue, value)
    val targetFraction = ((visualValue - range.start) / span).coerceIn(0f, 1f)
    val settledFraction by animateFloatAsState(
        targetFraction,
        if (systemAnimationsEnabled) spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow) else snap(),
        label = "slider-fill"
    )
    // During a pointer drag the thumb/fill must track the finger, not chase it with a spring.
    // Keep the restrained spring only for programmatic changes (reset, undo, selection).
    val fraction = sliderFillFraction(dragging, targetFraction, settledFraction)
    // Show the pointer's current value immediately; project state may be deliberately coalesced
    // while the preview engine applies rapid updates.
    val displayValue = latestFormatter.value?.invoke(visualValue) ?: if (range.start < 0f) {
        ((visualValue / max(abs(range.start), abs(range.endInclusive))) * 100f).roundToInt().toString()
    } else {
        (((visualValue - range.start) / span) * 100f).roundToInt().toString()
    }
    val reset = {
        latestOnReset.value()
        modified = false
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color(0xFFB0B8C5), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (modified) {
                Box(Modifier.padding(end = 5.dp).size(5.dp).clip(CircleShape).background(Color(0xFF0A84FF)))
            }
            Text(
                text = displayValue,
                color = if (modified) Color(0xFFDCEBFF) else Color(0xFF949CAB),
                fontSize = 12.sp,
                fontWeight = if (modified) FontWeight.Medium else FontWeight.Normal,
                textAlign = TextAlign.End,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier.pointerInput(label) { detectTapGestures(onDoubleTap = { reset() }) }
            )
            TextButton(
                onClick = reset,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 40.dp)
            ) { Text("Reset", fontSize = 10.sp) }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics {
                    contentDescription = "$label slider"
                    progressBarRangeInfo = ProgressBarRangeInfo(visualValue, range)
                    setProgress { requested ->
                        if (!requested.isFinite()) false else {
                            val next = requested.coerceIn(range)
                            latestOnDragStart.value()
                            latestOnValueChange.value(next)
                            latestOnDragEnd.value()
                            modified = true
                            true
                        }
                    }
                }
                .pointerInput(range, label) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragValue = latestValue.value
                            modified = true
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnDragStart.value()
                        },
                        onDragEnd = {
                            dragging = false
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnDragEnd.value()
                        },
                        onDragCancel = {
                            dragging = false
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnDragEnd.value()
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val oldValue = dragValue
                        val currentRange = latestRange.value
                        val sensitivity = (currentRange.endInclusive - currentRange.start) / size.width.coerceAtLeast(1)
                        dragValue = (dragValue + dragAmount * sensitivity).coerceIn(currentRange)
                        if (currentRange.start < 0f && ((oldValue < 0f && dragValue >= 0f) || (oldValue > 0f && dragValue <= 0f))) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        modified = true
                        latestOnValueChange.value(dragValue)
                    }
                }
                .pointerInput(range, label) {
                    detectTapGestures(
                        onTap = { offset ->
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            val fraction = (offset.x / width).coerceIn(0f, 1f)
                            val tappedValue = (range.start + fraction * span).coerceIn(range)
                            dragValue = tappedValue
                            modified = true
                            latestOnDragStart.value()
                            latestOnValueChange.value(tappedValue)
                            latestOnDragEnd.value()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDoubleTap = { reset() }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val trackWidth = maxWidth
            val bipolar = range.start < 0f && range.endInclusive > 0f
            val centerFraction = if (bipolar) ((0f - range.start) / span).coerceIn(0f, 1f) else 0f
            Box(
                Modifier.fillMaxWidth().height(trackHeight).clip(RoundedCornerShape(50)).background(Color(0xFF262B35))
            )
            val fillStart = if (bipolar) min(fraction, centerFraction) else 0f
            val fillEnd = if (bipolar) max(fraction, centerFraction) else fraction
            Box(
                Modifier
                    .offset(x = trackWidth * fillStart)
                    .width((trackWidth * (fillEnd - fillStart)).coerceAtLeast(0.dp))
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF0A84FF))
            )
            if (bipolar) {
                Box(
                    Modifier.offset(x = trackWidth * centerFraction - 0.5.dp)
                        .width(1.dp).height(9.dp).align(Alignment.CenterStart)
                        .background(Color(0xFF606876))
                )
            }
            Box(
                Modifier.offset(x = (trackWidth * fraction - thumbSize / 2).coerceIn(0.dp, (trackWidth - thumbSize).coerceAtLeast(0.dp)))
                    .size(thumbSize)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xFFF5F7FA))
                    .border(1.dp, Color(0xFF252A33), CircleShape)
            )
        }
    }
}
