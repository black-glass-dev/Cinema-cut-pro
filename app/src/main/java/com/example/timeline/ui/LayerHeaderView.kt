package com.example.timeline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.timeline.core.TrackType
import com.example.timeline.core.TimelineTrack

@Composable
fun LayerHeaderView(
    track: TimelineTrack,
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
    var showMenu by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .background(TimelineDesignTokens.TrackHeader)
            .border(0.5.dp, TimelineDesignTokens.Divider),
        contentAlignment = Alignment.Center
    ) {
        IconButton(
            onClick = { showMenu = true },
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = if (track.isLocked) Icons.Default.Lock else Icons.Default.MoreVert,
                contentDescription = if (track.isLocked) "Locked track options" else "Track options",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                onClick = { showMenu = false; onRename(track.name) }
            )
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
            DropdownMenuItem(
                text = { Text("Move Up") },
                enabled = !isMainLayer,
                onClick = { showMenu = false; onMoveUp() }
            )
            DropdownMenuItem(
                text = { Text("Move Down") },
                enabled = !isMainLayer,
                onClick = { showMenu = false; onMoveDown() }
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                enabled = !isMainLayer,
                onClick = { showMenu = false; onDelete() }
            )
        }
    }
}
