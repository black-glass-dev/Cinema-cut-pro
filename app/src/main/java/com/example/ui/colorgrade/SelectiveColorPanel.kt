package com.example.ui.colorgrade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.colorgrade.SelectiveColorParams
import com.example.model.colorgrade.SelectiveColorRange

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectiveColorPanel(
    params: SelectiveColorParams,
    onParamsChange: (SelectiveColorParams) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val labels = listOf("Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Magenta")
    val range = when (selectedTab) {
        0 -> params.red; 1 -> params.orange; 2 -> params.yellow; 3 -> params.green
        4 -> params.cyan; 5 -> params.blue; 6 -> params.purple; else -> params.magenta
    }
    fun updateRange(newRange: SelectiveColorRange) {
        onParamsChange(when (selectedTab) {
            0 -> params.copy(red = newRange); 1 -> params.copy(orange = newRange); 2 -> params.copy(yellow = newRange)
            3 -> params.copy(green = newRange); 4 -> params.copy(cyan = newRange); 5 -> params.copy(blue = newRange)
            6 -> params.copy(purple = newRange); else -> params.copy(magenta = newRange)
        })
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        ColorSectionCard("Selective color", "Adjust one color family without changing neighboring ranges") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                labels.forEachIndexed { index, label ->
                    FilterChip(selected = selectedTab == index, onClick = { selectedTab = index }, label = { Text(label, fontSize = 11.sp) })
                }
            }
        }
        ColorSectionCard("${labels[selectedTab]} range", "Hue shift · saturation · luminance · softness") {
            ColorControlSlider("Hue shift", range.hueShift, -.5f.. .5f, { updateRange(range.copy(hueShift = it)) }, { updateRange(range.copy(hueShift = 0f)) }, onDragStart, onDragEnd)
            ColorControlSlider("Saturation", range.saturation, -1f..1f, { updateRange(range.copy(saturation = it)) }, { updateRange(range.copy(saturation = 0f)) }, onDragStart, onDragEnd)
            ColorControlSlider("Luminance", range.luminance, -1f..1f, { updateRange(range.copy(luminance = it)) }, { updateRange(range.copy(luminance = 0f)) }, onDragStart, onDragEnd)
            ColorControlSlider("Softness", range.softness, .01f.. .5f, { updateRange(range.copy(softness = it)) }, { updateRange(range.copy(softness = .1f)) }, onDragStart, onDragEnd)
        }
    }
}
