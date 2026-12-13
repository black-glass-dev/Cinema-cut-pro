package com.example.ui.colorgrade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.colorgrade.ColorGradeParams
import com.example.model.colorgrade.ColorWheelParams

@Composable
fun LogWheelsPanel(
    gradeParams: ColorGradeParams,
    onParamsChange: (ColorGradeParams) -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            "Shadows" to gradeParams.shadows,
            "Midtones" to gradeParams.midtones,
            "Highlights" to gradeParams.highlights,
            "Offset" to gradeParams.offset
        ).forEach { (title, value) ->
            ColorWheelControl(
                title = title,
                params = value,
                modifier = Modifier.fillMaxWidth(),
                onVectorChange = { r, g, b ->
                    val updated = value.copy(r = r, g = g, b = b)
                    onParamsChange(when (title) {
                        "Shadows" -> gradeParams.copy(shadows = updated)
                        "Midtones" -> gradeParams.copy(midtones = updated)
                        "Highlights" -> gradeParams.copy(highlights = updated)
                        else -> gradeParams.copy(offset = updated)
                    })
                },
                onLumaChange = { l ->
                    val updated = value.copy(luma = l)
                    onParamsChange(when (title) {
                        "Shadows" -> gradeParams.copy(shadows = updated)
                        "Midtones" -> gradeParams.copy(midtones = updated)
                        "Highlights" -> gradeParams.copy(highlights = updated)
                        else -> gradeParams.copy(offset = updated)
                    })
                },
                onReset = {
                    onDragStart()
                    val reset = ColorWheelParams()
                    onParamsChange(when (title) {
                        "Shadows" -> gradeParams.copy(shadows = reset)
                        "Midtones" -> gradeParams.copy(midtones = reset)
                        "Highlights" -> gradeParams.copy(highlights = reset)
                        else -> gradeParams.copy(offset = reset)
                    })
                    onDragEnd()
                },
                onDragStart = onDragStart,
                onDragEnd = onDragEnd
            )
        }
    }
}
