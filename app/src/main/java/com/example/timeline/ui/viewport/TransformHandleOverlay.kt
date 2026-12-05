package com.example.timeline.ui.viewport

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TimelineClip
import com.example.timeline.core.transform.ClipTransform

import com.example.timeline.ui.TimelineViewModel

enum class DragMode {
    NONE, POSITION, SCALE, SCALE_TL, SCALE_TR, SCALE_BL, SCALE_BR, ROTATE, ANCHOR, CROP_L, CROP_R, CROP_T, CROP_B
}

@Composable
fun TransformHandleOverlay(
    clip: TimelineClip?,
    currentFrame: Long,
    timelineViewModel: TimelineViewModel,
    onUpdateClipTransform: (TimelineClip, ClipTransform, TimelineProject) -> Unit,
    onLiveTransformUpdate: (ClipTransform) -> Unit = {},
    modifier: Modifier = Modifier,
    activeOverlayMode: String = "BoundingBox", // Can be "BoundingBox", "Crop", "Perspective", etc.
    projectWidth: Int = 1920,
    projectHeight: Int = 1080,
    contentAspectRatio: Float = projectWidth.toFloat() / projectHeight.coerceAtLeast(1)
) {
    if (clip == null) return
    
    val transform = clip.transform
    val evaluatedTransform = transform.evaluateTransformAtFrame(currentFrame)
    val currentClipState = rememberUpdatedState(clip)
    val currentFrameState = rememberUpdatedState(currentFrame)
    val liveUpdateState = rememberUpdatedState(onLiveTransformUpdate)
    val commitUpdateState = rememberUpdatedState(onUpdateClipTransform)

    val baseWidth = projectWidth.toFloat().coerceAtLeast(1f)
    val baseHeight = projectHeight.toFloat().coerceAtLeast(1f)
    val (contentWidth, contentHeight) = LayerTransformGestureMath.fitContentSize(
        baseWidth, baseHeight, contentAspectRatio
    )
    // The resize outline follows the source rectangle, not the whole canvas. A square image in
    // a widescreen project therefore gets square, reachable corner handles.

    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var dragStartTransform by remember { mutableStateOf(clip.transform) }
    var initialTransform by remember { mutableStateOf(clip.transform) }
    var liveTransform by remember { mutableStateOf(clip.transform) }
    var dragStartOffset by remember { mutableStateOf(Offset.Zero) }
    var dragStartProject by remember { mutableStateOf(timelineViewModel.uiState.value.project) }
    var scaleDirection by remember { mutableStateOf(Offset(1f, 1f)) }
    var scaleStartLocal by remember { mutableStateOf(Offset.Zero) }
    var rotationStartAngle by remember { mutableFloatStateOf(0f) }

    fun viewportScale(size: Size): Float = LayerTransformGestureMath.fitScale(
        size.width, size.height, baseWidth, baseHeight
    )

    fun mapRawViewportToProjectCenter(offset: Offset, size: Size): Offset {
        val scale = viewportScale(size)
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        return Offset(
            LayerTransformGestureMath.projectDelta(offset.x - centerX, scale),
            LayerTransformGestureMath.projectDelta(offset.y - centerY, scale)
        )
    }

    /** Map touch coordinates through the inverse of the same project-pixel transform used by preview. */
    fun mapToCanvas(offset: Offset, size: Size, evalTrans: ClipTransform): Offset {
        val raw = mapRawViewportToProjectCenter(offset, size)
        val params = evalTrans.transformParams
        val anchor = Offset(
            (params.anchorX - 0.5f) * baseWidth,
            (params.anchorY - 0.5f) * baseHeight
        )
        val dx = raw.x - params.positionX - anchor.x
        val dy = raw.y - params.positionY - anchor.y
        val radians = Math.toRadians(-params.rotationDegrees.toDouble())
        val cos = kotlin.math.cos(radians).toFloat()
        val sin = kotlin.math.sin(radians).toFloat()
        val rotatedX = dx * cos - dy * sin
        val rotatedY = dx * sin + dy * cos
        val signedScaleX = params.scaleX * if (params.flipHorizontal) -1f else 1f
        val signedScaleY = params.scaleY * if (params.flipVertical) -1f else 1f
        val safeScaleX = if (kotlin.math.abs(signedScaleX) < 0.00001f) {
            if (signedScaleX < 0f) -0.00001f else 0.00001f
        } else signedScaleX
        val safeScaleY = if (kotlin.math.abs(signedScaleY) < 0.00001f) {
            if (signedScaleY < 0f) -0.00001f else 0.00001f
        } else signedScaleY
        return Offset(rotatedX / safeScaleX + anchor.x, rotatedY / safeScaleY + anchor.y)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
            .fillMaxSize()
            .pointerInput(clip.id) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val activeClip = currentClipState.value ?: clip
                        val activeTransform = activeClip.transform
                        val startEvaluatedTransform = activeTransform.evaluateTransformAtFrame(currentFrameState.value)
                        dragStartTransform = activeTransform
                        initialTransform = activeTransform
                        liveTransform = activeTransform
                        dragStartProject = timelineViewModel.uiState.value.project
                        val projPos = mapRawViewportToProjectCenter(offset, size.toSize())
                        val localPos = mapToCanvas(offset, size.toSize(), startEvaluatedTransform)
                        
                        dragStartOffset = projPos
                        
                        val scale = viewportScale(size.toSize())
                        val hw = contentWidth / 2f
                        val hh = contentHeight / 2f
                        fun screenDistance(first: Offset, second: Offset): Float {
                            val params = startEvaluatedTransform.transformParams
                            // Rotation and flips preserve length; apply the clip scale and the
                            // canvas fit scale to express hit slop in physical screen pixels.
                            return LayerTransformGestureMath.screenDistanceForHitTest(
                                first.x - second.x, first.y - second.y,
                                params.scaleX, params.scaleY, scale
                            )
                        }

                        // Simple Hit Test for Crop
                        if (activeOverlayMode == "Crop") {
                            val cp = startEvaluatedTransform.cropParams
                            val left = -hw + cp.cropLeft * contentWidth
                            val right = hw - cp.cropRight * contentWidth
                            val top = -hh + cp.cropTop * contentHeight
                            val bottom = hh - cp.cropBottom * contentHeight

                            val tX = localPos.x
                            val tY = localPos.y

                            if (screenDistance(localPos, Offset(left, tY)) < 40f * density) dragMode = DragMode.CROP_L
                            else if (screenDistance(localPos, Offset(right, tY)) < 40f * density) dragMode = DragMode.CROP_R
                            else if (screenDistance(localPos, Offset(tX, top)) < 40f * density) dragMode = DragMode.CROP_T
                            else if (screenDistance(localPos, Offset(tX, bottom)) < 40f * density) dragMode = DragMode.CROP_B
                            else dragMode = DragMode.POSITION
                        } else {
                            // Use a screen-sized hit target around visible handles. The previous
                            // hit test transformed the pointer in project pixels but compared it
                            // against dimensions from the wrong coordinate space, so corner drags
                            // often became moves and could never enlarge a layer.
                            val hitRadiusPx = 36f * density
                            val transformScaleY = kotlin.math.abs(startEvaluatedTransform.scaleY).coerceAtLeast(0.00001f)
                            val rotateHandleY = -hh - 30f * density / (scale * transformScaleY)
                            if (screenDistance(localPos, Offset(0f, rotateHandleY)) <= hitRadiusPx) {
                                val anchorX = (startEvaluatedTransform.anchorPointX - 0.5f) * baseWidth
                                val anchorY = (startEvaluatedTransform.anchorPointY - 0.5f) * baseHeight
                                val pointer = mapRawViewportToProjectCenter(offset, size.toSize())
                                rotationStartAngle = kotlin.math.atan2(
                                    pointer.y - startEvaluatedTransform.positionY - anchorY,
                                    pointer.x - startEvaluatedTransform.positionX - anchorX
                                )
                                dragMode = DragMode.ROTATE
                            } else {
                                val corners = listOf(
                                    Offset(-hw, -hh), Offset(hw, -hh),
                                    Offset(-hw, hh), Offset(hw, hh)
                                )
                                val nearestCorner = corners.minByOrNull { corner ->
                                    screenDistance(localPos, corner)
                                }
                                if (nearestCorner != null && screenDistance(localPos, nearestCorner) <= hitRadiusPx) {
                                    // Pick the nearest handle, even when a small layer's generous
                                    // touch targets overlap. Starting from the image's true corners
                                    // avoids treating an image-edge drag as a move.
                                    scaleDirection = Offset(
                                        if (nearestCorner.x < 0f) -1f else 1f,
                                        if (nearestCorner.y < 0f) -1f else 1f
                                    )
                                    scaleStartLocal = localPos
                                    dragMode = DragMode.SCALE
                                } else {
                                    dragMode = DragMode.POSITION
                                }
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val dragEvaluatedTransform = dragStartTransform.evaluateTransformAtFrame(currentFrameState.value)
                        val currentProjPos = mapRawViewportToProjectCenter(change.position, size.toSize())
                        val deltaX = currentProjPos.x - dragStartOffset.x
                        val deltaY = currentProjPos.y - dragStartOffset.y
                        
                        val scale = minOf(size.width / baseWidth, size.height / baseHeight)
                        
                        when (dragMode) {
                            DragMode.POSITION -> {
                                val newX = dragStartTransform.transformParams.positionX + deltaX
                                val newY = dragStartTransform.transformParams.positionY + deltaY
                                liveTransform = dragStartTransform.copy(
                                    transformParams = dragStartTransform.transformParams.copy(
                                        positionX = newX,
                                        positionY = newY
                                    )
                                )
                                liveUpdateState.value(liveTransform)
                            }
                            DragMode.SCALE -> {
                                val params = dragStartTransform.transformParams
                                val localPointer = mapToCanvas(change.position, size.toSize(), dragEvaluatedTransform)
                                val scaleFactor = LayerTransformGestureMath.proportionalScaleFactor(
                                    startX = scaleStartLocal.x,
                                    startY = scaleStartLocal.y,
                                    currentX = localPointer.x,
                                    currentY = localPointer.y,
                                    cornerX = scaleDirection.x,
                                    cornerY = scaleDirection.y,
                                    halfWidth = contentWidth / 2f,
                                    halfHeight = contentHeight / 2f
                                )
                                // Apply one uniform multiplier so corners resize proportionally.
                                // A visible lower bound prevents accidental near-zero shrink from
                                // making the item impossible to grab and enlarge again.
                                val currentScaleX = params.scaleX.coerceIn(0.03f, 100f)
                                val currentScaleY = params.scaleY.coerceIn(0.03f, 100f)
                                val nextScaleX = (currentScaleX * scaleFactor).coerceIn(0.03f, 100f)
                                val appliedFactor = nextScaleX / currentScaleX
                                val nextScaleY = (currentScaleY * appliedFactor).coerceIn(0.03f, 100f)
                                liveTransform = dragStartTransform.copy(
                                    transformParams = params.copy(scaleX = nextScaleX, scaleY = nextScaleY)
                                )
                                liveUpdateState.value(liveTransform)
                            }
                            DragMode.ROTATE -> {
                                val pointer = mapRawViewportToProjectCenter(change.position, size.toSize())
                                val params = dragStartTransform.transformParams
                                val anchorX = (params.anchorX - 0.5f) * baseWidth
                                val anchorY = (params.anchorY - 0.5f) * baseHeight
                                val pointerAngle = kotlin.math.atan2(
                                    pointer.y - params.positionY - anchorY,
                                    pointer.x - params.positionX - anchorX
                                )
                                val deltaDegrees = Math.toDegrees((pointerAngle - rotationStartAngle).toDouble()).toFloat()
                                liveTransform = dragStartTransform.copy(
                                    transformParams = params.copy(rotationDegrees = params.rotationDegrees + deltaDegrees)
                                )
                                liveUpdateState.value(liveTransform)
                            }
                            DragMode.CROP_L -> {
                                val localDeltaX = mapToCanvas(change.position, size.toSize(), dragEvaluatedTransform).x - mapToCanvas(change.previousPosition, size.toSize(), dragEvaluatedTransform).x
                                val cropChange = localDeltaX / contentWidth
                                val newCropL = (dragStartTransform.cropParams.cropLeft + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropRight)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropLeft = newCropL))
                                liveTransform = dragStartTransform
                                liveUpdateState.value(liveTransform)
                            }
                            DragMode.CROP_R -> {
                                val localDeltaX = mapToCanvas(change.position, size.toSize(), dragEvaluatedTransform).x - mapToCanvas(change.previousPosition, size.toSize(), dragEvaluatedTransform).x
                                val cropChange = -localDeltaX / contentWidth
                                val newCropR = (dragStartTransform.cropParams.cropRight + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropLeft)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropRight = newCropR))
                                liveTransform = dragStartTransform
                                liveUpdateState.value(liveTransform)
                            }
                            DragMode.CROP_T -> {
                                val localDeltaY = mapToCanvas(change.position, size.toSize(), dragEvaluatedTransform).y - mapToCanvas(change.previousPosition, size.toSize(), dragEvaluatedTransform).y
                                val cropChange = localDeltaY / contentHeight
                                val newCropT = (dragStartTransform.cropParams.cropTop + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropBottom)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropTop = newCropT))
                                liveTransform = dragStartTransform
                                liveUpdateState.value(liveTransform)
                            }
                            DragMode.CROP_B -> {
                                val localDeltaY = mapToCanvas(change.position, size.toSize(), dragEvaluatedTransform).y - mapToCanvas(change.previousPosition, size.toSize(), dragEvaluatedTransform).y
                                val cropChange = -localDeltaY / contentHeight
                                val newCropB = (dragStartTransform.cropParams.cropBottom + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropTop)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropBottom = newCropB))
                                liveTransform = dragStartTransform
                                liveUpdateState.value(liveTransform)
                            }
                            else -> {}
                        }
                    },
                    onDragEnd = {
                        dragMode = DragMode.NONE
                        liveUpdateState.value(liveTransform)
                        commitUpdateState.value(currentClipState.value ?: clip, liveTransform, dragStartProject)
                    },
                    onDragCancel = {
                        dragMode = DragMode.NONE
                        liveUpdateState.value(initialTransform)
                    }
                )
            }
    ) {
        val scale = minOf(size.width / baseWidth, size.height / baseHeight)
        val viewportOffsetX = (size.width - baseWidth * scale) / 2f
        val viewportOffsetY = (size.height - baseHeight * scale) / 2f
        
        val matrix = Matrix()
        matrix.translate(viewportOffsetX + baseWidth * scale / 2f, viewportOffsetY + baseHeight * scale / 2f)
        matrix.translate(evaluatedTransform.positionX * scale, evaluatedTransform.positionY * scale)
        // Transform origin uses normalized viewport coordinates, matching graphicsLayer.
        val anchorOffsetX = (evaluatedTransform.anchorPointX - 0.5f) * baseWidth * scale
        val anchorOffsetY = (evaluatedTransform.anchorPointY - 0.5f) * baseHeight * scale
        matrix.translate(anchorOffsetX, anchorOffsetY)
        matrix.rotateZ(evaluatedTransform.rotationDegrees)
        matrix.scale(
            evaluatedTransform.scaleX * if (evaluatedTransform.flipHorizontal) -1f else 1f,
            evaluatedTransform.scaleY * if (evaluatedTransform.flipVertical) -1f else 1f
        )
        matrix.translate(-anchorOffsetX, -anchorOffsetY)
        
        withTransform({
            transform(matrix)
        }) {
            when (activeOverlayMode) {
                "Crop" -> drawCropOverlay(contentWidth * scale, contentHeight * scale, evaluatedTransform.cropParams)
                "Perspective" -> drawPerspectiveOverlay(contentWidth * scale, contentHeight * scale, evaluatedTransform.perspectiveParams)
                else -> {
                    val boxWidth = contentWidth * scale
                    val boxHeight = contentHeight * scale
                    drawBoundingBoxOverlay(boxWidth, boxHeight)
                    val handleY = -boxHeight / 2f - 30f * density
                    drawLine(
                        color = Color.Cyan,
                        start = Offset(0f, -boxHeight / 2f),
                        end = Offset(0f, handleY),
                        strokeWidth = 2f * density
                    )
                    drawCircle(Color.White, radius = 8f * density, center = Offset(0f, handleY))
                    drawCircle(Color.Cyan, radius = 8f * density, center = Offset(0f, handleY), style = androidx.compose.ui.graphics.drawscope.Stroke(2f * density))
                    drawAnchorPointOverlay(anchorOffsetX, anchorOffsetY)
                }
            }
        }
        }

        if (activeOverlayMode == "BoundingBox") {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.78f))
            ) {
                TextButton(onClick = {
                    val before = timelineViewModel.uiState.value.project
                    val updated = clip.transform.copy(
                        transformParams = clip.transform.transformParams.copy(
                            rotationDegrees = clip.transform.transformParams.rotationDegrees - 90f
                        )
                    )
                    onLiveTransformUpdate(updated)
                    onUpdateClipTransform(clip, updated, before)
                }) { Text("↶ 90°", color = Color.White) }
                TextButton(onClick = {
                    val before = timelineViewModel.uiState.value.project
                    val updated = clip.transform.copy(
                        transformParams = clip.transform.transformParams.copy(
                            flipHorizontal = !clip.transform.transformParams.flipHorizontal
                        )
                    )
                    onLiveTransformUpdate(updated)
                    onUpdateClipTransform(clip, updated, before)
                }) { Text("Flip ↔", color = Color.White) }
                TextButton(onClick = {
                    val before = timelineViewModel.uiState.value.project
                    val updated = clip.transform.copy(
                        transformParams = clip.transform.transformParams.copy(
                            flipVertical = !clip.transform.transformParams.flipVertical
                        )
                    )
                    onLiveTransformUpdate(updated)
                    onUpdateClipTransform(clip, updated, before)
                }) { Text("Flip ↕", color = Color.White) }
            }
        }
    }
}
