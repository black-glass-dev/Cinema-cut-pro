package com.example.ui.export

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
fun ExportCodecPanel(
    settings: ExportSettings,
    capabilities: DeviceColorCapabilitySnapshot,
    onSettingsChanged: (ExportSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val main10Supported = Build.VERSION.SDK_INT >= 31 && capabilities.hevcMain10 && capabilities.abgr2101010
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Codec & Bit Depth", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text("Codec", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(settings.codec == ExportCodec.H264, { onSettingsChanged(settings.copy(codec = ExportCodec.H264, bitDepth = 8, exportHDR = false, colorOutput = ExportColorSettings.ColorOutput.Rec709)) }, label = { Text("H.264 (AVC)") })
            FilterChip(settings.codec == ExportCodec.H265, { onSettingsChanged(settings.copy(codec = ExportCodec.H265)) }, label = { Text("H.265 (HEVC)") })
        }
        Text("Bit Depth", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(settings.bitDepth == 8, { onSettingsChanged(settings.copy(bitDepth = 8, exportHDR = false, colorOutput = ExportColorSettings.ColorOutput.Rec709)) }, label = { Text("8-bit") })
            FilterChip(settings.bitDepth == 10, { onSettingsChanged(settings.copy(codec = ExportCodec.H265, bitDepth = 10)) }, label = { Text("10-bit (Main10)") })
        }
        Text(
            if (main10Supported) "Device encoder: HEVC Main10 10-bit surface supported" else "Requires Android 12+ hardware HEVC Main10 10-bit surface encoder",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
