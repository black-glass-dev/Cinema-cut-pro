package com.example.ui.colorgrade

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.colorgrade.ColorWheelParams
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun ColorWheelControl(
    title: String,
    params: ColorWheelParams,
    onVectorChange: (Float, Float, Float) -> Unit,
    onLumaChange: (Float) -> Unit,
    onReset: () -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val viewConfiguration = LocalViewConfiguration.current
    var showNumericInput by remember { mutableStateOf(false) }
    val latestOnVectorChange = rememberUpdatedState(onVectorChange)
    val latestOnLumaChange = rememberUpdatedState(onLumaChange)
    val latestOnDragStart = rememberUpdatedState(onDragStart)
    val latestOnDragEnd = rememberUpdatedState(onDragEnd)

    if (showNumericInput) {
        var rStr by remember { mutableStateOf(params.r.toString()) }
        var gStr by remember { mutableStateOf(params.g.toString()) }
        var bStr by remember { mutableStateOf(params.b.toString()) }
        AlertDialog(
            onDismissRequest = { showNumericInput = false },
            title = { Text("Set Color Vector") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rStr, onValueChange = { rStr = it },
                        label = { Text("Red") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = gStr, onValueChange = { gStr = it },
                        label = { Text("Green") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = bStr, onValueChange = { bStr = it },
                        label = { Text("Blue") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    latestOnDragStart.value()
                    latestOnVectorChange.value(
                        (rStr.toFloatOrNull() ?: params.r).coerceIn(-1f, 1f),
                        (gStr.toFloatOrNull() ?: params.g).coerceIn(-1f, 1f),
                        (bStr.toFloatOrNull() ?: params.b).coerceIn(-1f, 1f)
                    )
                    latestOnDragEnd.value()
                    showNumericInput = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showNumericInput = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (params.r != 0f || params.g != 0f || params.b != 0f || params.luma != 0f) Color(0xFF172233) else Color(0xFF12161D), shape = MaterialTheme.shapes.medium)
            .border(if (params.r != 0f || params.g != 0f || params.b != 0f || params.luma != 0f) 1.dp else 0.5.dp, if (params.r != 0f || params.g != 0f || params.b != 0f || params.luma != 0f) Color(0xFF0A84FF) else Color(0xFF28313D), MaterialTheme.shapes.medium)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title.uppercase(),
                    color = Color(0xFFF2F4F8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "R ${"%+.2f".format(java.util.Locale.US, params.r)} · G ${"%+.2f".format(java.util.Locale.US, params.g)} · B ${"%+.2f".format(java.util.Locale.US, params.b)}",
                    color = Color(0xFFB0B8C5), fontSize = 10.sp, maxLines = 1
                )
            }
            IconButton(onClick = onReset, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset $title",
                    tint = Color.LightGray,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Color Wheel
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .aspectRatio(1f)
            ) {
                    var bitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
                    val wheelSizePx = with(LocalDensity.current) { 160.dp.toPx().toInt() }
                    LaunchedEffect(wheelSizePx) {
                        val androidBitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            ColorWheelBitmapGenerator.generateCpuBitmap(wheelSizePx)
                        }
                        bitmap = androidBitmap.asImageBitmap()
                    }

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = size.minDimension / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        
                        bitmap?.let {
                            val topLeft = Offset(center.x - radius, center.y - radius)
                            // One canonical bitmap renderer keeps the visible hue ring and the
                            // pointer's screen-clockwise HSV mapping in exact directional agreement.
                            drawImage(it, topLeft = topLeft, alpha = 0.72f)
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = 0.95f), Color.Transparent),
                                center = center,
                                radius = radius
                            ),
                            radius = radius,
                            center = center,
                            alpha = 0.65f
                        )
                        // Mark the neutral center and its tap-to-reset target.
                        drawCircle(Color(0xFF27303D), 8.dp.toPx(), center)
                        drawCircle(Color.White, 5.dp.toPx(), center)

                        // Border
                        drawCircle(
                            color = Color.DarkGray,
                            radius = radius,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                // Draggable Puck
                Box(modifier = Modifier.fillMaxSize()
                    .semantics { contentDescription = "$title color wheel" }
                    .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var longPressJob: Job? = scope.launch {
                            delay(viewConfiguration.longPressTimeoutMillis)
                            showNumericInput = true
                        }
                        
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = minOf(size.width, size.height).toFloat() / 2f
                        
                        var dx = down.position.x - center.x
                        var dy = down.position.y - center.y
                        var dist = hypot(dx, dy)
                        
                        latestOnDragStart.value()
                        var isCenterTap = dist < radius * 0.15f
                        if (isCenterTap) {
                            latestOnVectorChange.value(0f, 0f, 0f)
                        } else {
                            if (dist > radius) {
                                dx = dx / dist * radius
                                dy = dy / dist * radius
                                dist = radius
                            }
                            val wheel = ColorWheelVectorMath.fromPosition(dx / radius, dy / radius)
                            latestOnVectorChange.value(wheel.r, wheel.g, wheel.b)
                        }
                        
                        var pointer = down
                        while (true) {
                            val event = awaitPointerEvent()
                            pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!pointer.pressed) break
                            
                            val distMoved = (pointer.position - down.position).getDistance()
                            if (distMoved > viewConfiguration.touchSlop) {
                                longPressJob?.cancel()
                                longPressJob = null
                            }
                            
                            pointer.consume()
                            
                            dx = pointer.position.x - center.x
                            dy = pointer.position.y - center.y
                            dist = hypot(dx, dy)
                            
                            if (isCenterTap && dist > radius * 0.15f) {
                                isCenterTap = false
                            }
                            
                            if (!isCenterTap) {
                                if (dist > radius) {
                                    dx = dx / dist * radius
                                    dy = dy / dist * radius
                                    dist = radius
                                }
                                val wheel = ColorWheelVectorMath.fromPosition(dx / radius, dy / radius)
                                latestOnVectorChange.value(wheel.r, wheel.g, wheel.b)
                            }
                        }
                        longPressJob?.cancel()
                        latestOnDragEnd.value()
                    }
                }) {
                    val maxRadiusPx = LocalDensity.current.run { 80.dp.toPx() }
                    val centerPx = maxRadiusPx
                    
                    val x = (params.r * cos(0f) + params.g * cos(2.0944f) + params.b * cos(4.1888f)) / 1.5f
                    val y = (params.r * sin(0f) + params.g * sin(2.0944f) + params.b * sin(4.1888f)) / -1.5f
                    val px = (x * maxRadiusPx).coerceIn(-maxRadiusPx, maxRadiusPx) + centerPx
                    val py = (y * maxRadiusPx).coerceIn(-maxRadiusPx, maxRadiusPx) + centerPx

                    Box(
                        modifier = Modifier
                            .offset(
                                x = with(LocalDensity.current) { px.toDp() - 8.dp },
                                y = with(LocalDensity.current) { py.toDp() - 8.dp }
                            )
                            .size(16.dp)
                            .background(Color.White, CircleShape)
                            .border(2.dp, Color.Black, CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Horizontal Luminance Slider / Dial
            ColorControlSlider(
                label = "Luma",
                value = params.luma,
                range = -1f..1f,
                onValueChange = {
                    latestOnLumaChange.value(it)
                },
                onDragStart = { latestOnDragStart.value() },
                onDragEnd = { latestOnDragEnd.value() },
                onReset = { latestOnLumaChange.value(0f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
