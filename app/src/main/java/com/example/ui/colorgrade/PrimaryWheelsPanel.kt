package com.example.ui.colorgrade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.colorgrade.ColorGradeParams
import com.example.model.colorgrade.ColorWheelParams

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrimaryWheelsPanel(
    gradeParams: ColorGradeParams,
    onParamsChange: (ColorGradeParams) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val columnWidth = if (maxWidth >= 400.dp) (maxWidth - 8.dp) / 2 else maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF111722), RoundedCornerShape(9.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("PRIMARY WHEELS", color = Color(0xFFF2F4F8), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Hue around the ring · drag inward for subtle color · center resets chroma", color = Color(0xFFACB6C5), fontSize = 10.sp)
                }
                TextButton(onClick = {
                    onDragStart()
                    onParamsChange(ColorGradeParams())
                    onDragEnd()
                }) { Text("Reset all", color = Color(0xFF9FCBFF)) }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WheelCard("Lift", gradeParams.lift, { onParamsChange(gradeParams.copy(lift = it)) }, columnWidth, onDragStart, onDragEnd)
                WheelCard("Gamma", gradeParams.gamma, { onParamsChange(gradeParams.copy(gamma = it)) }, columnWidth, onDragStart, onDragEnd)
                WheelCard("Gain", gradeParams.gain, { onParamsChange(gradeParams.copy(gain = it)) }, columnWidth, onDragStart, onDragEnd)
                WheelCard("Offset", gradeParams.offset, { onParamsChange(gradeParams.copy(offset = it)) }, columnWidth, onDragStart, onDragEnd)
            }
            if (com.example.BuildConfig.DEBUG) {
                val renderer = remember { ColorWheelRenderer() }
                Text(
                    "Wheel renderer: ${renderer.activeMode.name}${renderer.fallbackReason.takeUnless { it == "None" }?.let { " · $it" } ?: ""}",
                    color = Color(0xFF8E9AAF), fontSize = 10.sp,
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF111722), RoundedCornerShape(7.dp)).padding(9.dp)
                )
            }
        }
    }
}

@Composable
private fun WheelCard(
    title: String,
    value: ColorWheelParams,
    onChange: (ColorWheelParams) -> Unit,
    width: androidx.compose.ui.unit.Dp,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit
) {
    ColorWheelControl(
        title = title,
        params = value,
        modifier = Modifier.width(width),
        onVectorChange = { r, g, b -> onChange(value.copy(r = r, g = g, b = b)) },
        onLumaChange = { l -> onChange(value.copy(luma = l)) },
        onReset = {
            onDragStart()
            onChange(ColorWheelParams())
            onDragEnd()
        },
        onDragStart = onDragStart,
        onDragEnd = onDragEnd
    )
}
