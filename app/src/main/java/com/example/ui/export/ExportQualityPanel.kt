package com.example.ui.export

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.timeline.export.model.ExportQualityPreset
import com.example.timeline.export.model.ExportSettings
import java.util.Locale

@Composable
fun ExportQualityPanel(
    settings: ExportSettings,
    onSettingsChanged: (ExportSettings) -> Unit,
    modifier: Modifier = Modifier,
    sourceResolution: Pair<Int, Int>? = null
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Video Quality", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        val resOptions = ExportSettingsDefaults.resolutionOptions(
            settings.resolutionWidth,
            settings.resolutionHeight,
            sourceResolution
        )
        Column {
            Text("Resolution", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "4K UHD is an output canvas, not a lossless guarantee. Original uses exact source dimensions when all enabled clips share one supported size; graded video is re-encoded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (sourceResolution != null && (sourceResolution.first % 2 != 0 || sourceResolution.second % 2 != 0)) {
                Text(
                    "Source ${sourceResolution.first}×${sourceResolution.second} has odd dimensions; this encode path requires even dimensions. Choose an even output size; padding/stretching is not applied silently.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (sourceResolution != null &&
                (maxOf(sourceResolution.first, sourceResolution.second) > 3840 || minOf(sourceResolution.first, sourceResolution.second) > 2160)
            ) {
                Text(
                    "Source ${sourceResolution.first}×${sourceResolution.second} exceeds this export adapter's 3840×2160 envelope; exact source-size export is unavailable here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                resOptions.forEach { option ->
                    FilterChip(
                        selected = settings.resolutionWidth == option.width && settings.resolutionHeight == option.height,
                        onClick = {
                            val updated = settings.copy(resolutionWidth = option.width, resolutionHeight = option.height)
                            val presetBitrate = ExportSettingsDefaults.bitrateForQualityPreset(
                                updated.qualityPreset,
                                option.width,
                                option.height,
                                updated.frameRate
                            )
                            onSettingsChanged(
                                if (presetBitrate == null) updated
                                else updated.copy(videoBitrate = presetBitrate, maxBitrate = presetBitrate)
                            )
                        },
                        label = { Text(option.label) }
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Frame Rate", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${String.format(Locale.US, "%.3f", settings.frameRate.floatValue)} fps — source rate is preserved. Mixed or variable frame rates are rejected because conversion is not implemented yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column {
            Text("Bitrate Mode", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(ExportSettings.BitrateMode.VBR, ExportSettings.BitrateMode.CBR).forEach { mode ->
                    FilterChip(
                        selected = settings.bitrateMode == mode,
                        onClick = { onSettingsChanged(settings.copy(bitrateMode = mode)) },
                        label = { Text(mode.name) }
                    )
                }
            }
        }

        Column {
            Text("Quality Preset", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                ExportQualityPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = settings.qualityPreset == preset,
                        onClick = {
                            val updated = settings.copy(qualityPreset = preset)
                            val presetBitrate = ExportSettingsDefaults.bitrateForQualityPreset(
                                preset,
                                updated.resolutionWidth,
                                updated.resolutionHeight,
                                updated.frameRate
                            )
                            onSettingsChanged(
                                if (presetBitrate == null) updated
                                else updated.copy(videoBitrate = presetBitrate, maxBitrate = presetBitrate)
                            )
                        },
                        label = { Text(preset.name) }
                    )
                }
            }
        }

        val bitratesMbps = listOf(5, 10, 20, 50, 100)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Target Video Bitrate · ${String.format(Locale.US, "%.1f", settings.videoBitrate / 1_000_000f)} Mbps",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                bitratesMbps.forEach { mbps ->
                    val bitrate = mbps * 1_000_000
                    FilterChip(
                        selected = settings.videoBitrate == bitrate,
                        onClick = {
                            onSettingsChanged(
                                settings.copy(
                                    videoBitrate = bitrate,
                                    maxBitrate = bitrate,
                                    qualityPreset = ExportQualityPreset.CUSTOM
                                )
                            )
                        },
                        label = { Text("$mbps Mbps") }
                    )
                }
            }
            Text("Manual target · 1–100 Mbps · actual acceptance depends on this device's selected encoder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = (settings.videoBitrate / 1_000_000f).coerceIn(1f, 100f),
                onValueChange = { mbps ->
                    val bitrate = (mbps * 1_000_000f).toInt().coerceIn(1_000_000, 100_000_000)
                    onSettingsChanged(settings.copy(
                        videoBitrate = bitrate,
                        maxBitrate = bitrate,
                        qualityPreset = ExportQualityPreset.CUSTOM
                    ))
                },
                valueRange = 1f..100f,
                steps = 98
            )
        }
    }
}
