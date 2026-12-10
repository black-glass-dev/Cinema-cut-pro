package com.example.ui.export

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.timeline.export.model.ExportCodec
import com.example.timeline.export.model.ExportColorSettings
import com.example.timeline.export.model.ExportSettings
import com.example.timeline.media.DeviceColorCapabilitySnapshot

@Composable
fun ExportColorPanel(
    settings: ExportSettings,
    capabilities: DeviceColorCapabilitySnapshot,
    onSettingsChanged: (ExportSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val profiles = listOf(
        "Rec.709 SDR" to ExportColorSettings.ColorOutput.Rec709,
        "Rec.2020 SDR · unavailable" to ExportColorSettings.ColorOutput.Rec2020,
        "HLG HDR" to ExportColorSettings.ColorOutput.HLG,
        "HDR10 PQ" to ExportColorSettings.ColorOutput.PQ
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("COLOR OUTPUT", color = Color(0xFF8B94A3), fontSize = 9.5.sp, letterSpacing = 0.8.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            profiles.forEach { (label, profile) ->
                val selected = settings.colorOutput == profile
                val enabled = profile != ExportColorSettings.ColorOutput.Rec2020 || canSelectRec2020Sdr10Bit()
                ExportMicroPill(label, selected, enabled = enabled) {
                    val updated = when (profile) {
                        ExportColorSettings.ColorOutput.Rec709 -> settings.copy(exportHDR = false, colorOutput = profile)
                        ExportColorSettings.ColorOutput.Rec2020 -> settings.copy(codec = ExportCodec.H265, bitDepth = 10, exportHDR = false, colorOutput = profile)
                        ExportColorSettings.ColorOutput.HLG, ExportColorSettings.ColorOutput.PQ -> settings.copy(codec = ExportCodec.H265, bitDepth = 10, exportHDR = true, colorOutput = profile)
                    }
                    onSettingsChanged(updated)
                }
            }
        }
        Text(
            "Rec.2020 SDR/Main10 is unavailable in the current 8-bit SDR effect graph. HLG/PQ remain explicit HDR transfers and are never selected automatically.",
            color = Color(0xFF7E8796), fontSize = 9.5.sp
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).background(Color(0xFF0C0E12), MaterialTheme.shapes.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Capability("API ${Build.VERSION.SDK_INT}", true)
            Capability(capabilities.hardwareHevcEncoderName ?: "HW Encoder —", capabilities.hardwareHevcEncoderName != null)
            Capability("Main10", capabilities.hevcMain10)
            Capability("ABGR10", capabilities.abgr2101010)
            Capability("P010", capabilities.yuvP010)
            Capability("Surface", capabilities.surfaceInput)
            Capability("HDR Edit", capabilities.hdrEditing)
        }
    }
}

@Composable
private fun Capability(label: String, available: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(4.dp).background(if (available) Color(0xFF30D158) else Color(0xFF606876), MaterialTheme.shapes.small))
        Text(label, color = if (available) Color(0xFFB7C1CE) else Color(0xFF687280), fontSize = 8.5.sp, maxLines = 1)
    }
}
