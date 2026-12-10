package com.example.ui.export

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val main10Supported = Build.VERSION.SDK_INT >= 29 && capabilities.hevcMain10 &&
        (capabilities.abgr2101010 || capabilities.yuvP010 || capabilities.surfaceInput)
    val main10HdrTransferSelected = canSelectMain10ForCurrentColorMode(settings.exportHDR, settings.colorOutput)
    val main10SdrUnavailable = !main10HdrTransferSelected
    val options = listOf(
        "H.264 8-bit" to (settings.codec == ExportCodec.H264 && settings.bitDepth == 8),
        "HEVC 8-bit" to (settings.codec == ExportCodec.H265 && settings.bitDepth == 8),
        "HEVC 10-bit Main10" to (settings.codec == ExportCodec.H265 && settings.bitDepth == 10)
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("CODEC", color = Color(0xFF8B94A3), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            options.forEachIndexed { index, (label, selected) ->
                val click = {
                    val updated = when (index) {
                        0 -> settings.copy(codec = ExportCodec.H264, bitDepth = 8, exportHDR = false, colorOutput = ExportColorSettings.ColorOutput.Rec709)
                        1 -> settings.copy(codec = ExportCodec.H265, bitDepth = 8, exportHDR = false, colorOutput = ExportColorSettings.ColorOutput.Rec709)
                        else -> settings.copy(codec = ExportCodec.H265, bitDepth = 10)
                    }
                    onSettingsChanged(updated)
                }
                val enabled = index != 2 || !main10SdrUnavailable
                ExportMicroPill(label, selected, enabled = enabled, onClick = click)
            }
        }
        Text(
            when {
                main10SdrUnavailable -> "SDR Main10 is unavailable: this SDR effect graph uses 8-bit RGBA textures. Select an HDR transfer before choosing 10-bit; no conversion is applied automatically."
                main10Supported -> "Main10 encoder capability is advertised · ${capabilities.hardwareHevcEncoderName ?: "HEVC encoder"}; actual output is verified after encoding"
                else -> "Main10 requires Android 10+ and an advertised 10-bit encoder input path"
            },
            color = if (main10Supported && !main10SdrUnavailable) Color(0xFF30D158) else Color(0xFF7E8796),
            fontSize = 9.5.sp,
            maxLines = 2
        )
    }
}

@Composable
internal fun ExportMicroPill(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(6.dp)
    val fill by animateColorAsState(if (selected) Color(0xFF13263C) else Color(0xFF171A20), label = "export-pill-fill")
    val text by animateColorAsState(if (!enabled) Color(0xFF646B76) else if (selected) Color(0xFFF2F4F8) else Color(0xFF949CAB), label = "export-pill-text")
    Row(
        Modifier.height(28.dp).clip(shape).background(fill)
            .border(if (selected) 1.dp else 0.5.dp, if (selected) Color(0xFF0A84FF) else Color(0xFF282D37), shape)
            .graphicsLayer { val s = if (pressed) 0.97f else 1f; scaleX = s; scaleY = s }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(label, color = text, fontSize = 10.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1)
    }
}
