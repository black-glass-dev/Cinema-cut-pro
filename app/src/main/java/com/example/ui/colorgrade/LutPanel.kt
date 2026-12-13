package com.example.ui.colorgrade

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.model.adjustments.LogProfile
import com.example.model.colorgrade.lut.LutEntry
import com.example.model.colorgrade.lut.LutRepository
import com.example.timeline.engine.preview.PreviewEngineType
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LutPanel(
    selectedLutId: String?,
    intensity: Float,
    onLutSelected: (String?) -> Unit,
    onIntensityChanged: (Float) -> Unit,
    onIntensityChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    engineType: PreviewEngineType = PreviewEngineType.MEDIA3_FALLBACK,
    inputLogProfile: LogProfile = LogProfile.NONE,
    onRetryGpuPreview: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var luts by remember { mutableStateOf<List<LutEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val mode = if (inputLogProfile != LogProfile.NONE && inputLogProfile != LogProfile.DLOG_M) "Post-CST · Display" else "Direct · Input"

    fun refreshLuts() {
        coroutineScope.launch {
            LutRepository.initialize(context)
            luts = LutRepository.getLuts()
            isLoading = false
        }
    }
    LaunchedEffect(Unit) { refreshLuts() }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) coroutineScope.launch {
            val result = LutRepository.importLut(context, uri)
            val entry = result.getOrNull()
            if (entry != null) {
                LutRepository.ensureLoaded(context, entry.id)
                luts = LutRepository.getLuts()
                isLoading = false
                onLutSelected(entry.id)
            }
        }
    }

    Column(modifier.fillMaxWidth().heightIn(min = 280.dp, max = 560.dp).background(Color(0xFF0B1017)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("LUT Library", color = Color(0xFFF2F4F8), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text(mode, Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(Color(0xFF171A20)).padding(horizontal = 6.dp, vertical = 3.dp), color = Color(0xFF9AA2B1), fontSize = 8.5.sp, maxLines = 1)
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "lut-import-scale")
            Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF13263C))
                .border(0.75.dp, Color(0xFF0A84FF), RoundedCornerShape(6.dp)).graphicsLayer { scaleX = scale; scaleY = scale }
                .clickable(interactionSource = interaction, indication = null) { filePicker.launch("*/*") }
                .padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF0A84FF), modifier = Modifier.size(14.dp))
                Text("Import", color = Color(0xFFDCEBFF), fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (engineType == PreviewEngineType.VLC_NATIVE || engineType == PreviewEngineType.FFMPEG_NATIVE) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("GPU preview is off · ${engineType.name}", color = Color(0xFFFFD60A), fontSize = 9.sp, modifier = Modifier.weight(1f), maxLines = 1)
                Text("Retry GPU", Modifier.clickable(onClick = onRetryGpuPreview).padding(4.dp), color = Color(0xFF0A84FF), fontSize = 9.sp)
            }
        }
        if (selectedLutId != null) {
            ColorControlSlider(
                label = "Intensity",
                value = intensity,
                range = 0f..1f,
                onValueChange = onIntensityChanged,
                onReset = { onIntensityChanged(1f); onIntensityChangeFinished() },
                onDragEnd = onIntensityChangeFinished,
                valueFormatter = { "${(it * 100).toInt()}%" }
            )
        }
        when {
            isLoading -> Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
            luts.isEmpty() -> Text("No LUTs imported", color = Color(0xFF7E8796), fontSize = 10.sp, modifier = Modifier.padding(6.dp))
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().heightIn(min = 144.dp)
            ) {
                item(key = "none") {
                    LutCard(entry = null, isSelected = selectedLutId == null, onClick = { onLutSelected(null) }, onDelete = null)
                }
                items(luts, key = { it.id }) { entry ->
                    LutCard(entry, selectedLutId == entry.id, onClick = {
                        coroutineScope.launch {
                            if (LutRepository.ensureLoaded(context, entry.id) != null) onLutSelected(entry.id)
                        }
                    }, onDelete = {
                        coroutineScope.launch {
                            if (LutRepository.deleteLut(entry.id)) {
                                luts = LutRepository.getLuts()
                                if (selectedLutId == entry.id) onLutSelected(null)
                            }
                        }
                    })
                }
            }
        }
    }
}

@Composable
fun LutCard(entry: LutEntry?, isSelected: Boolean, onClick: () -> Unit, onDelete: (() -> Unit)?) {
    val shape = RoundedCornerShape(8.dp)
    val target = if (isSelected) Color(0xFF122338) else Color(0xFF151920)
    val systemAnimationsEnabled = rememberSystemAnimationsEnabled()
    val fill by animateColorAsState(target, animationSpec = if (systemAnimationsEnabled) androidx.compose.animation.core.tween(150) else androidx.compose.animation.core.snap(), label = "lut-card-fill")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(fill)
            .border(if (isSelected) 1.dp else 0.5.dp, if (isSelected) Color(0xFF0A84FF) else Color(0xFF262C36), shape)
            .semantics { selected = isSelected; contentDescription = "${entry?.name ?: "No LUT"}${if (isSelected) ", selected" else ""}" }
            .clickable(onClick = onClick).padding(start = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry?.name ?: "None", color = if (isSelected) Color(0xFFF2F4F8) else Color(0xFFB8C0CC), fontSize = 9.5.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry != null) Text(
                when {
                    entry.size <= 0 -> "Metadata unavailable"
                    entry.is1D -> "1D · ${entry.size} samples"
                    else -> "3D · ${entry.size}³"
                },
                color = Color(0xFF7E8796), fontSize = 8.sp
            )
        }
        if (isSelected) Box(Modifier.padding(end = 3.dp).size(5.dp).clip(CircleShape).background(Color(0xFF0A84FF)))
        if (onDelete != null) IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Delete ${entry?.name ?: "LUT"}", tint = Color(0xFF7E8796), modifier = Modifier.size(14.dp))
        } else if (isSelected && entry != null) {
            Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color(0xFF0A84FF), modifier = Modifier.size(14.dp))
        }
    }
}
