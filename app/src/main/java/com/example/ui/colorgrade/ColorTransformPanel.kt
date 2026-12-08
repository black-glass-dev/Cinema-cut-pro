package com.example.ui.colorgrade

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.adjustments.ColorSpaceProfile
import com.example.model.adjustments.LogProfile
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.model.adjustments.engine.AdjustmentShaderProgram
import com.example.model.adjustments.engine.ToneMappingMode
import com.example.timeline.engine.preview.PreviewEngineType
import com.example.timeline.media.VideoStreamInfo
import java.util.Locale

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
    modifier: Modifier = Modifier,
    engineType: PreviewEngineType = PreviewEngineType.MEDIA3_FALLBACK,
    onRetryGpuPreview: () -> Unit = {}
) {
    Column(modifier.fillMaxWidth().background(Color(0xFF0C0E12)).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CstSection("SOURCE & PIPELINE") {
            FlowRow(maxItemsInEachRow = 2, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val resolution = videoStream?.let {
                    val fps = it.frameRate?.fpsAsFloat?.let { value -> String.format(Locale.US, "%.0fp", value) } ?: "—p"
                    "${it.width}×${it.height} · $fps"
                } ?: "Resolution —"
                val depthChroma = "${videoStream?.bitDepth?.let { "${it}-bit" } ?: "—bit"} · ${videoStream?.chromaSubsampling ?: "chroma unknown"}"
                val logName = params.inputLogProfile.displayName.let { "Log: $it" }
                val signal = videoStream?.let { when { it.isHdr && it.isLog -> "HDR / Log"; it.isHdr -> "HDR"; it.isLog -> "Log"; else -> "SDR" } } ?: "SDR"
                val gpu = when (precisionTier) {
                    AdjustmentShaderProgram.PrecisionTier.FP32 -> "RT: FP32"
                    AdjustmentShaderProgram.PrecisionTier.FP16 -> "RT: FP16"
                    AdjustmentShaderProgram.PrecisionTier.SDR8_FALLBACK -> "RT: 8-bit"
                    AdjustmentShaderProgram.PrecisionTier.UNKNOWN -> "RT: unknown"
                    null -> "GPU: probing"
                }
                MetricPill(resolution)
                MetricPill(depthChroma)
                MetricPill(logName)
                MetricPill("Signal: $signal")
                MetricPill(gpu, when (precisionTier) {
                    AdjustmentShaderProgram.PrecisionTier.FP32 -> Color(0xFF30D158)
                    AdjustmentShaderProgram.PrecisionTier.FP16 -> Color(0xFF0A84FF)
                    else -> Color(0xFF949CAB)
                })
                MetricPill("Engine: ${engineType.name}")
            }
            if (engineType == PreviewEngineType.VLC_NATIVE || engineType == PreviewEngineType.FFMPEG_NATIVE) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Live GPU off (${engineType.name})", Modifier.weight(1f), color = Color(0xFFFFD60A), fontSize = 9.sp)
                    CstMicroPill("Retry GPU", false, onRetryGpuPreview)
                }
            }
        }
        CstSection("INPUT LOG PROFILE · ${params.inputLogProfile.displayName}") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LogProfile.entries.forEach { profile ->
                    CstMicroPill(profile.displayName, profile == params.inputLogProfile) {
                        onUpdateParams("Input Log Profile") { it.copy(inputLogProfile = profile, inputLogType = "None") }
                    }
                }
            }
            if (params.inputLogProfile == LogProfile.DLOG_M && params.lutId.isNullOrBlank()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("D-Log M needs an assigned input .cube LUT", Modifier.weight(1f), color = Color(0xFFFFD60A), fontSize = 9.5.sp)
                    CstMicroPill("Choose LUT", false, onOpenLutTab)
                }
            }
        }
        CstSection("INPUT COLOR SPACE · ${params.inputColorSpace.displayName}") {
            val spaces = listOf(
                ColorSpaceProfile.REC_709 to "Rec.709",
                ColorSpaceProfile.SONY_SGAMUT3_CINE to "S-Gamut3.Cine",
                ColorSpaceProfile.SONY_SGAMUT3 to "S-Gamut3",
                ColorSpaceProfile.REC_2020 to "Rec.2020",
                ColorSpaceProfile.DCI_P3 to "DCI-P3",
                ColorSpaceProfile.ARRI_WIDE_GAMUT_3 to "LogC3 AWG3",
                ColorSpaceProfile.ARRI_WIDE_GAMUT_4 to "LogC4 AWG4",
                ColorSpaceProfile.CANON_CINEMA_GAMUT to "Cinema Gamut",
                ColorSpaceProfile.APPLE_WIDE_GAMUT to "Apple WG",
                ColorSpaceProfile.FUJI_FGAMUT to "F-Gamut",
                ColorSpaceProfile.DJI_DGAMUT to "D-Gamut",
                ColorSpaceProfile.RED_WIDE_GAMUT_RGB to "REDWideGamut",
                ColorSpaceProfile.BLACKMAGIC_WIDE_GAMUT to "BMD WG",
                ColorSpaceProfile.DAVINCI_WIDE_GAMUT to "DaVinci WG",
                ColorSpaceProfile.ACES_AP0 to "ACES AP0",
                ColorSpaceProfile.ACES_AP1 to "ACES AP1"
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                spaces.forEach { (space, label) -> CstMicroPill(label, params.inputColorSpace == space) { onUpdateParams("Input Color Space") { it.copy(inputColorSpace = space) } } }
            }
        }
        CstSection("OUTPUT COLOR SPACE · ${params.outputColorSpace.displayName}") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(ColorSpaceProfile.REC_709, ColorSpaceProfile.REC_2020, ColorSpaceProfile.REC_2020_LINEAR, ColorSpaceProfile.HLG, ColorSpaceProfile.PQ).forEach { space ->
                    CstMicroPill(space.displayName, params.outputColorSpace == space) { onUpdateParams("Output Color Space") { it.copy(outputColorSpace = space) } }
                }
            }
        }
        CstSection("TONE MAPPING · ${toneLabel(params.toneMappingMode)}") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(ToneMappingMode.NONE, ToneMappingMode.SIMPLE, ToneMappingMode.FILMIC, ToneMappingMode.HIGHLIGHT_ROLLOFF).forEach { mode ->
                    CstMicroPill(toneLabel(mode), params.toneMappingMode == mode) { onUpdateParams("Tone Mapping") { it.copy(toneMappingMode = mode) } }
                }
            }
            if (params.toneMappingMode == ToneMappingMode.HIGHLIGHT_ROLLOFF) {
                ColorControlSlider(
                    label = "Highlight Rolloff",
                    value = params.highlightRolloff,
                    range = 0f..1f,
                    onValueChange = { value -> onStartGesture(); onUpdateParams("Highlight Rolloff") { it.copy(highlightRolloff = value) } },
                    onReset = { onUpdateParams("Highlight Rolloff") { it.copy(highlightRolloff = 0.5f) } },
                    onDragEnd = { onEndGesture("Highlight Rolloff") },
                    valueFormatter = { "${(it * 100).toInt()}%" }
                )
            }
        }
        OutlinedButton(
            onClick = {
                onStartGesture()
                onUpdateParams("Reset Transform") { it.copy(inputLogProfile = LogProfile.NONE, inputLogType = "None", inputColorSpace = ColorSpaceProfile.REC_709, outputColorSpace = ColorSpaceProfile.REC_709, toneMappingMode = ToneMappingMode.NONE, highlightRolloff = 0f) }
                onEndGesture("Reset Transform")
            },
            modifier = Modifier.height(28.dp),
            shape = RoundedCornerShape(6.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 0.dp)
        ) { Text("Reset Transform", fontSize = 9.5.sp) }
    }
}

private fun toneLabel(mode: ToneMappingMode) = when (mode) {
    ToneMappingMode.NONE -> "None"
    ToneMappingMode.SIMPLE -> "Simple"
    ToneMappingMode.FILMIC -> "ACES Filmic"
    ToneMappingMode.HIGHLIGHT_ROLLOFF -> "Rolloff"
    ToneMappingMode.PRESERVE_SATURATION -> "Preserve Sat."
}

@Composable
private fun CstSection(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF14171D))
            .border(0.5.dp, Color(0xFF252B35), RoundedCornerShape(8.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = Color(0xFF8B94A3), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
        content()
    }
}

@Composable
private fun MetricPill(label: String, color: Color = Color(0xFFB9C2CE)) {
    Text(label, Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF0C0E12)).padding(horizontal = 7.dp, vertical = 4.dp), color = color, fontSize = 9.5.sp, maxLines = 1)
}

@Composable
private fun CstMicroPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(6.dp)
    val fill by animateColorAsState(if (selected) Color(0xFF13263C) else Color(0xFF1A1E26), label = "cst-pill-fill")
    val text by animateColorAsState(if (selected) Color.White else Color(0xFF9AA2B1), label = "cst-pill-text")
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "cst-pill-scale")
    Text(
        label,
        Modifier.height(25.dp).clip(shape).background(fill)
            .border(1.dp, if (selected) Color(0xFF0A84FF) else Color.Transparent, shape)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        color = text,
        fontSize = 10.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
    )
}
