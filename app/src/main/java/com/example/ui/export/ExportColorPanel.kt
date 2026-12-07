package com.example.ui.export

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Color Profile", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(settings.colorOutput == ExportColorSettings.ColorOutput.Rec709 && !settings.exportHDR, { onSettingsChanged(settings.copy(exportHDR = false, colorOutput = ExportColorSettings.ColorOutput.Rec709)) }, label = { Text("Rec.709 SDR") })
            FilterChip(settings.colorOutput == ExportColorSettings.ColorOutput.Rec2020 && !settings.exportHDR, { onSettingsChanged(settings.copy(codec = ExportCodec.H265, bitDepth = 10, exportHDR = false, colorOutput = ExportColorSettings.ColorOutput.Rec2020)) }, label = { Text("Rec.2020 10-bit SDR") })
            FilterChip(settings.colorOutput == ExportColorSettings.ColorOutput.HLG && settings.exportHDR, { onSettingsChanged(settings.copy(codec = ExportCodec.H265, bitDepth = 10, exportHDR = true, colorOutput = ExportColorSettings.ColorOutput.HLG)) }, label = { Text("HLG HDR (10-bit)") })
            FilterChip(settings.colorOutput == ExportColorSettings.ColorOutput.PQ && settings.exportHDR, { onSettingsChanged(settings.copy(codec = ExportCodec.H265, bitDepth = 10, exportHDR = true, colorOutput = ExportColorSettings.ColorOutput.PQ)) }, label = { Text("HDR10 PQ (10-bit)") })
        }
        Text(
            "API ${Build.VERSION.SDK_INT} · Main10: ${yesNo(capabilities.hevcMain10)} · 10-bit surface: ${yesNo(capabilities.abgr2101010)} · HDR10: ${yesNo(capabilities.hevcMain10Hdr10)} · HDR editing: ${yesNo(capabilities.hdrEditing)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun yesNo(value: Boolean) = if (value) "yes" else "no"
