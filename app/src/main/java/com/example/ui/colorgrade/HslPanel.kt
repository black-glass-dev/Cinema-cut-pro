package com.example.ui.colorgrade

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.colorgrade.HslQualifierParams

@Composable
fun HslPanel(
    params: HslQualifierParams,
    onParamsChange: (HslQualifierParams) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    isEyedropperActive: Boolean = false,
    onToggleEyedropper: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showRanges by rememberSaveable { mutableStateOf(true) }
    val animationsEnabled = rememberSystemAnimationsEnabled()
    ColorSectionCard("Qualifier", "Select a hue and tonal range, then adjust only the selected pixels") {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Enable qualifier", Modifier.weight(1f), color = Color(0xFFDCE4EF), fontSize = 12.sp)
            Switch(checked = params.enabled, onCheckedChange = { onParamsChange(params.copy(enabled = it)) })
            IconButton(onClick = onToggleEyedropper, modifier = Modifier.width(44.dp)) {
                Icon(Icons.Default.Colorize, contentDescription = "Pick qualifier hue", tint = if (isEyedropperActive) MaterialTheme.colorScheme.primary else Color(0xFFBBC6D5))
            }
        }
        if (params.enabled) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = params.showMatte, onCheckedChange = { onParamsChange(params.copy(showMatte = it)) })
                Text("Show matte", color = Color(0xFFD3DCE8), fontSize = 11.sp)
                Spacer(Modifier.width(12.dp))
                Checkbox(checked = params.invertMask, onCheckedChange = { onParamsChange(params.copy(invertMask = it)) })
                Text("Invert", color = Color(0xFFD3DCE8), fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showRanges = !showRanges }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) {
                    Text(if (showRanges) "Hide ranges" else "Show ranges", color = Color(0xFF9FCBFF), fontSize = 10.sp)
                }
            }
            AnimatedVisibility(
                visible = showRanges,
                enter = if (animationsEnabled) fadeIn(tween(140)) else EnterTransition.None,
                exit = if (animationsEnabled) fadeOut(tween(110)) else ExitTransition.None
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HslControl("Hue center", params.hueCenter, 0f..1f, .5f, onDragStart, onDragEnd, { onParamsChange(params.copy(hueCenter = it)) }, { onParamsChange(params.copy(hueCenter = .5f)) })
                    HslControl("Hue width", params.hueWidth, .01f..0.5f, .1f, onDragStart, onDragEnd, { onParamsChange(params.copy(hueWidth = it)) }, { onParamsChange(params.copy(hueWidth = .1f)) })
                    HslControl("Hue feather", params.hueFeather, 0f..0.5f, .1f, onDragStart, onDragEnd, { onParamsChange(params.copy(hueFeather = it)) }, { onParamsChange(params.copy(hueFeather = .1f)) })
                    HslControl("Saturation min", params.saturationMin, 0f..1f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(saturationMin = it.coerceAtMost(params.saturationMax))) }, { onParamsChange(params.copy(saturationMin = 0f)) })
                    HslControl("Saturation max", params.saturationMax, 0f..1f, 1f, onDragStart, onDragEnd, { onParamsChange(params.copy(saturationMax = it.coerceAtLeast(params.saturationMin))) }, { onParamsChange(params.copy(saturationMax = 1f)) })
                    HslControl("Saturation feather", params.saturationFeather, 0f..0.5f, .1f, onDragStart, onDragEnd, { onParamsChange(params.copy(saturationFeather = it)) }, { onParamsChange(params.copy(saturationFeather = .1f)) })
                    HslControl("Luminance min", params.luminanceMin, 0f..1f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(luminanceMin = it.coerceAtMost(params.luminanceMax))) }, { onParamsChange(params.copy(luminanceMin = 0f)) })
                    HslControl("Luminance max", params.luminanceMax, 0f..1f, 1f, onDragStart, onDragEnd, { onParamsChange(params.copy(luminanceMax = it.coerceAtLeast(params.luminanceMin))) }, { onParamsChange(params.copy(luminanceMax = 1f)) })
                    HslControl("Luminance feather", params.luminanceFeather, 0f..0.5f, .1f, onDragStart, onDragEnd, { onParamsChange(params.copy(luminanceFeather = it)) }, { onParamsChange(params.copy(luminanceFeather = .1f)) })
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Adjust within mask", Modifier.weight(1f), color = Color(0xFFF2F4F8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            HslControl("Hue shift", params.hueShift, -.5f.. .5f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(hueShift = it)) }, { onParamsChange(params.copy(hueShift = 0f)) })
            HslControl("Saturation", params.saturation, 0f..2f, 1f, onDragStart, onDragEnd, { onParamsChange(params.copy(saturation = it)) }, { onParamsChange(params.copy(saturation = 1f)) }, { "${(it * 100f).toInt()}%" })
            HslControl("Luminance", params.luminance, -1f..1f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(luminance = it)) }, { onParamsChange(params.copy(luminance = 0f)) })
            HslControl("Contrast", params.contrast, -1f..1f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(contrast = it)) }, { onParamsChange(params.copy(contrast = 0f)) })
            HslControl("Temperature", params.temperature, -1f..1f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(temperature = it)) }, { onParamsChange(params.copy(temperature = 0f)) })
            HslControl("Tint", params.tint, -1f..1f, 0f, onDragStart, onDragEnd, { onParamsChange(params.copy(tint = it)) }, { onParamsChange(params.copy(tint = 0f)) })
        }
    }
}

@Composable
private fun HslControl(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    neutral: Float,
    start: () -> Unit,
    end: () -> Unit,
    change: (Float) -> Unit,
    reset: () -> Unit,
    format: ((Float) -> String)? = null
) {
    ColorControlSlider(label, value, range, change, reset, start, end, Modifier.fillMaxWidth(), format)
}

@Composable
fun HslParamSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    defaultValue: Float = 0f
) {
    HslControl(label, value, min..max, defaultValue, onDragStart, onDragEnd, onValueChange, { onValueChange(defaultValue) })
}
