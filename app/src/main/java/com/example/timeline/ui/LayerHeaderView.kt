package com.example.timeline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.timeline.core.TrackType

import androidx.compose.foundation.clickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import com.example.timeline.core.TimelineTrack

@Composable
fun LayerHeaderView(
    track: TimelineTrack,
    trackIndex: Int,
    onRename: (String) -> Unit = {},
    onDelete: () -> Unit = {},
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    onToggleLock: () -> Unit = {},
    isMainLayer: Boolean = false,
    onTogglePin: () -> Unit = {},
    onMoveToMainLayer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .background(TimelineDesignTokens.TrackHeader)
            .border(0.5.dp, TimelineDesignTokens.Divider)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        var showMenu by remember { mutableStateOf(false) }

        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.weight(1f).clickable { showMenu = true }
        ) {
            Text(
                text = if (isMainLayer) "MAIN" else "${if (track.type == TrackType.VIDEO) "V" else "A"}$trackIndex",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = { showMenu = false; onRename(track.name) })
                if (!isMainLayer && track.type == TrackType.VIDEO && track.clips.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text("Move clip to Main Layer") },
                        onClick = { showMenu = false; onMoveToMainLayer() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (track.isLocked) "Unlock Track" else "Lock Track") },
                    onClick = { showMenu = false; onToggleLock() }
                )
                DropdownMenuItem(
                    text = { Text(if (track.isLayerPinned) "Unpin Layer" else "Pin Layer") },
                    enabled = !isMainLayer,
                    onClick = { showMenu = false; onTogglePin() }
                )
                DropdownMenuItem(text = { Text("Move Up") }, enabled = !isMainLayer, onClick = { showMenu = false; onMoveUp() })
                DropdownMenuItem(text = { Text("Move Down") }, enabled = !isMainLayer, onClick = { showMenu = false; onMoveDown() })
                DropdownMenuItem(text = { Text("Delete") }, enabled = !isMainLayer, onClick = { showMenu = false; onDelete() })
            }
        }
    }
}
