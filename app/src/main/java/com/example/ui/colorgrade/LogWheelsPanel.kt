package com.example.ui.colorgrade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.colorgrade.ColorGradeParams
import com.example.model.colorgrade.ColorRangeParams
import com.example.model.colorgrade.ColorWheelParams

@Composable
fun LogWheelsPanel(
    gradeParams: ColorGradeParams,
    onParamsChange: (ColorGradeParams) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val wheels = listOf(
        "Shadows" to ColorWheelParams(gradeParams.shadows.r, gradeParams.shadows.g, gradeParams.shadows.b, gradeParams.shadows.luma),
        "Midtones" to ColorWheelParams(gradeParams.midtones.r, gradeParams.midtones.g, gradeParams.midtones.b, gradeParams.midtones.luma),
        "Highlights" to ColorWheelParams(gradeParams.highlights.r, gradeParams.highlights.g, gradeParams.highlights.b, gradeParams.highlights.luma),
        "Offset" to gradeParams.offset
    )

    fun updateRange(title: String, wheel: ColorWheelParams): ColorGradeParams = when (title) {
        "Shadows" -> gradeParams.copy(shadows = gradeParams.shadows.copy(r = wheel.r, g = wheel.g, b = wheel.b, luma = wheel.luma))
        "Midtones" -> gradeParams.copy(midtones = gradeParams.midtones.copy(r = wheel.r, g = wheel.g, b = wheel.b, luma = wheel.luma))
        "Highlights" -> gradeParams.copy(highlights = gradeParams.highlights.copy(r = wheel.r, g = wheel.g, b = wheel.b, luma = wheel.luma))
        else -> gradeParams.copy(offset = wheel)
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        wheels.forEach { (title, value) ->
            ColorWheelControl(
                title = title,
                params = value,
                modifier = Modifier.fillMaxWidth(),
                onVectorChange = { r, g, b -> onParamsChange(updateRange(title, value.copy(r = r, g = g, b = b))) },
                onLumaChange = { l -> onParamsChange(updateRange(title, value.copy(luma = l))) },
                onReset = {
                    onDragStart()
                    val reset = ColorWheelParams()
                    if (title == "Shadows") onParamsChange(gradeParams.copy(shadows = ColorRangeParams()))
                    else if (title == "Midtones") onParamsChange(gradeParams.copy(midtones = ColorRangeParams()))
                    else if (title == "Highlights") onParamsChange(gradeParams.copy(highlights = ColorRangeParams()))
                    else onParamsChange(updateRange(title, reset))
                    onDragEnd()
                },
                onDragStart = onDragStart,
                onDragEnd = onDragEnd
            )
        }
    }
}
