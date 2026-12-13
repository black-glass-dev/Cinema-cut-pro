package com.example.ui.colorgrade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.colorgrade.CurveParams
import com.example.model.colorgrade.CurvePoint

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CurvesPanel(
    curveParams: CurveParams,
    onParamsChange: (CurveParams) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Master", "Red", "Green", "Blue", "Luma", "Hue vs Hue", "Hue vs Sat", "Hue vs Luma", "Sat vs Sat", "Luma vs Sat")
    val currentPoints = curvePoints(curveParams, selected)
    val channelColor = when (selected) {
        1 -> Color(0xFFFF5B64)
        2 -> Color(0xFF53D987)
        3 -> Color(0xFF55A5FF)
        else -> Color(0xFFE7EDF5)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ColorSectionCard("Curves", "Tap to add a point · drag to shape · long-press a point to remove") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                tabs.forEachIndexed { index, label ->
                    FilterChip(
                        selected = selected == index,
                        onClick = { selected = index },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0xFF171D27),
                            selectedContainerColor = Color(0xFF153454),
                            labelColor = Color(0xFFB7C2D0),
                            selectedLabelColor = Color(0xFFF4F8FF)
                        ),
                        modifier = Modifier.heightIn(min = 40.dp)
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF111722), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tabs[selected], color = channelColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${currentPoints.size} points", color = Color(0xFF9AA7B8), fontSize = 10.sp)
            TextButton(onClick = {
                val neutral = if (selected <= 4) listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
                    else listOf(CurvePoint(0f, .5f), CurvePoint(1f, .5f))
                onDragStart()
                onParamsChange(withCurvePoints(curveParams, selected, neutral))
                onDragEnd()
            }) { Text("Reset", color = Color(0xFF9FCBFF)) }
        }
        CurveEditorControl(
            points = currentPoints,
            onPointsChanged = { onParamsChange(withCurvePoints(curveParams, selected, it)) },
            onDragStart = onDragStart,
            onDragEnd = onDragEnd,
            lineColor = channelColor,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun curvePoints(params: CurveParams, index: Int) = when (index) {
    0 -> params.masterPoints
    1 -> params.redPoints
    2 -> params.greenPoints
    3 -> params.bluePoints
    4 -> params.lumaPoints
    5 -> params.hueVsHuePoints
    6 -> params.hueVsSatPoints
    7 -> params.hueVsLumaPoints
    8 -> params.satVsSatPoints
    else -> params.lumaVsSatPoints
}

private fun withCurvePoints(params: CurveParams, index: Int, points: List<CurvePoint>) = when (index) {
    0 -> params.copy(masterPoints = points)
    1 -> params.copy(redPoints = points)
    2 -> params.copy(greenPoints = points)
    3 -> params.copy(bluePoints = points)
    4 -> params.copy(lumaPoints = points)
    5 -> params.copy(hueVsHuePoints = points)
    6 -> params.copy(hueVsSatPoints = points)
    7 -> params.copy(hueVsLumaPoints = points)
    8 -> params.copy(satVsSatPoints = points)
    else -> params.copy(lumaVsSatPoints = points)
}
