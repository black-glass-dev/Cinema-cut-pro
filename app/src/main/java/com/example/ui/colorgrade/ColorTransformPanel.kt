package com.example.ui.colorgrade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.adjustments.ColorSpaceProfile
import com.example.model.adjustments.LogProfile
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.model.adjustments.engine.ToneMappingMode
import com.example.model.adjustments.engine.AdjustmentShaderProgram
import com.example.timeline.media.VideoStreamInfo

private val PanelBg = Color(0xFF171B1C)
private val SectionHead = Color(0xFF3D4546)
private val SectionBody = Color(0xFF242A2B)
private val Accent = Color(0xFF3198FF)
private val Muted = Color(0xFFABB5B6)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColorTransformPanel(
    params: VideoAdjustmentParams,
    videoStream: VideoStreamInfo?,
    precisionTier: AdjustmentShaderProgram.PrecisionTier?,
    onUpdateParams: (label: String, updater: (VideoAdjustmentParams) -> VideoAdjustmentParams) -> Unit,
    onStartGesture: () -> Unit,
    onEndGesture: (String) -> Unit,
    onOpenLutTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.background(PanelBg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = SectionBody), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Text("SOURCE & PIPELINE INFO", Modifier.fillMaxWidth().background(SectionHead).padding(12.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    InfoLine("Resolution / FPS", videoStream?.let { "${it.width} × ${it.height} · ${it.frameRate?.fpsAsFloat?.let { fps -> "%.3f fps".format(java.util.Locale.US, fps) } ?: "— fps"}" } ?: "—")
                    InfoLine("Bit depth", videoStream?.bitDepth?.let { "${it}-bit" } ?: "Unknown")
                    InfoLine("Chroma", videoStream?.chromaSubsampling ?: "—")
                    InfoLine("Detected Log", videoStream?.detectedLogProfile?.takeIf { it.isNotBlank() } ?: "None detected")
                    InfoLine("Confidence", videoStream?.detectionConfidence ?: "Unknown")
                    InfoLine("Signal", videoStream?.let { stream -> when { stream.isHdr && stream.isLog -> "HDR / Log"; stream.isHdr -> "HDR"; stream.isLog -> "Log"; else -> "SDR" } } ?: "SDR / Unknown")
                    InfoLine("GPU Pipeline", when (precisionTier) { AdjustmentShaderProgram.PrecisionTier.FP32 -> "FP32"; AdjustmentShaderProgram.PrecisionTier.FP16 -> "FP16"; AdjustmentShaderProgram.PrecisionTier.SDR8_FALLBACK -> "8-bit"; null -> "Probing…" }, Accent)
                }
            }
        }

        TransformSection("INPUT LOG PROFILE", if (params.inputLogProfile == LogProfile.NONE) "Auto / None" else "Assigned: ${params.inputLogProfile.displayName}") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LogProfile.entries.forEach { profile ->
                    SelectChip(profile.displayName, profile == params.inputLogProfile) {
                        onUpdateParams("Input Log Profile") { it.copy(inputLogProfile = profile, inputLogType = if (profile == LogProfile.NONE) "None" else profile.displayName) }
                    }
                }
            }
            if (params.inputLogProfile == LogProfile.DLOG_M && params.lutId.isNullOrBlank()) {
                Row(Modifier.fillMaxWidth().background(Color(0xFF49371C), RoundedCornerShape(8.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("DJI D-Log M requires an assigned .cube input LUT before export", Modifier.weight(1f), color = Color(0xFFFFD27A), fontSize = 12.sp)
                    Button(onClick = onOpenLutTab) { Text("Choose LUT") }
                }
            }
        }
        TransformSection("INPUT COLOR SPACE", params.inputColorSpace.name.replace('_', ' ')) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                ColorSpaceProfile.entries.forEach { space -> SelectChip(space.name.replace('_', ' '), params.inputColorSpace == space) { onUpdateParams("Input Color Space") { it.copy(inputColorSpace = space) } } }
            }
        }
        TransformSection("OUTPUT COLOR SPACE", params.outputColorSpace.name.replace('_', ' ')) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(ColorSpaceProfile.REC_709, ColorSpaceProfile.REC_2020, ColorSpaceProfile.REC_2020_LINEAR, ColorSpaceProfile.HLG, ColorSpaceProfile.PQ).forEach { space ->
                    SelectChip(space.name.replace('_', ' '), params.outputColorSpace == space) { onUpdateParams("Output Color Space") { it.copy(outputColorSpace = space) } }
                }
            }
        }
        TransformSection("TONE MAPPING", params.toneMappingMode.name.replace('_', ' ')) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(ToneMappingMode.NONE, ToneMappingMode.SIMPLE, ToneMappingMode.FILMIC, ToneMappingMode.HIGHLIGHT_ROLLOFF).forEach { mode ->
                    SelectChip(mode.name.replace('_', ' '), params.toneMappingMode == mode) { onUpdateParams("Tone Mapping") { it.copy(toneMappingMode = mode) } }
                }
            }
            if (params.toneMappingMode == ToneMappingMode.HIGHLIGHT_ROLLOFF) {
                Text("Highlight Rolloff · ${"%.2f".format(java.util.Locale.US, params.highlightRolloff)}", color = Muted, fontSize = 12.sp)
                Slider(value = params.highlightRolloff, onValueChange = { v -> onStartGesture(); onUpdateParams("Highlight Rolloff") { it.copy(highlightRolloff = v) } }, valueRange = 0f..1f, onValueChangeFinished = { onEndGesture("Highlight Rolloff") })
            }
        }
        Button(onClick = {
            onStartGesture()
            onUpdateParams("Reset Transform") { it.copy(inputLogProfile = LogProfile.NONE, inputLogType = "None", inputColorSpace = ColorSpaceProfile.REC_709, outputColorSpace = ColorSpaceProfile.REC_709, toneMappingMode = ToneMappingMode.NONE, highlightRolloff = 0f) }
            onEndGesture("Reset Transform")
        }) { Text("Reset Transform") }
    }
}

@Composable
private fun TransformSection(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SectionBody), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Text(title, Modifier.fillMaxWidth().background(SectionHead).padding(horizontal = 12.dp, vertical = 10.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(subtitle, Modifier.padding(start = 12.dp, top = 8.dp), color = Muted, fontSize = 11.sp)
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        }
    }
}

@Composable
private fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, fontSize = 11.sp) }, colors = AssistChipDefaults.assistChipColors(containerColor = if (selected) Color(0xFF20364A) else Color(0xFF252B2C), labelColor = if (selected) Accent else Color.White))
}

@Composable
private fun InfoLine(label: String, value: String, valueColor: Color = Color.White) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Muted, fontSize = 12.sp)
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
