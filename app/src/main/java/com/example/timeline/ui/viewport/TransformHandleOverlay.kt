package com.example.timeline.ui.viewport

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.toSize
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
    projectHeight: Int = 1080
) {
    if (clip == null) return
    
    val transform = clip.transform
    val evaluatedTransform = transform.evaluateTransformAtFrame(currentFrame)
    
    val baseWidth = projectWidth.toFloat().coerceAtLeast(1f)
    val baseHeight = projectHeight.toFloat().coerceAtLeast(1f)
    
    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var dragStartTransform by remember { mutableStateOf(clip.transform) }
    var initialTransform by remember { mutableStateOf(clip.transform) }
    var liveTransform by remember { mutableStateOf(clip.transform) }
    var dragStartOffset by remember { mutableStateOf(Offset.Zero) }
    var dragStartProject by remember { mutableStateOf(timelineViewModel.uiState.value.project) }
    var scaleDirection by remember { mutableStateOf(Offset(1f, 1f)) }

    fun mapToCanvas(offset: Offset, size: Size, evalTrans: ClipTransform): Offset {
        val scale = minOf(size.width / baseWidth, size.height / baseHeight)
        val viewportOffsetX = (size.width - baseWidth * scale) / 2f
        val viewportOffsetY = (size.height - baseHeight * scale) / 2f
        
        // This calculates normalized projection points
        val projX = (offset.x - viewportOffsetX - baseWidth * scale / 2f) / scale
        val projY = (offset.y - viewportOffsetY - baseHeight * scale / 2f) / scale
        
        // Android graphics Matrix for inverse map
        val matrix = android.graphics.Matrix()
        matrix.postTranslate(evalTrans.positionX, evalTrans.positionY)
        matrix.postRotate(evalTrans.rotationDegrees, evalTrans.anchorPointX, evalTrans.anchorPointY)
        matrix.postScale(evalTrans.scaleX, evalTrans.scaleY, evalTrans.anchorPointX, evalTrans.anchorPointY)
        
        val inverse = android.graphics.Matrix()
        matrix.invert(inverse)
        
        val pts = floatArrayOf(projX, projY)
        inverse.mapPoints(pts)
        
        return Offset(pts[0], pts[1])
    }
    
    fun mapRawViewportToProjectCenter(offset: Offset, size: Size): Offset {
        val scale = minOf(size.width / baseWidth, size.height / baseHeight)
        val viewportOffsetX = (size.width - baseWidth * scale) / 2f
        val viewportOffsetY = (size.height - baseHeight * scale) / 2f
        
        val projX = (offset.x - viewportOffsetX - baseWidth * scale / 2f) / scale
        val projY = (offset.y - viewportOffsetY - baseHeight * scale / 2f) / scale
        
        return Offset(projX, projY)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(clip.id) {
                detectDragGestures(
                    onDragStart = { offset ->
                        dragStartTransform = clip.transform
                        initialTransform = clip.transform
                        liveTransform = clip.transform
                        dragStartProject = timelineViewModel.uiState.value.project
                        val projPos = mapRawViewportToProjectCenter(offset, size.toSize())
                        val localPos = mapToCanvas(offset, size.toSize(), evaluatedTransform)
                        
                        dragStartOffset = projPos
                        
                        val scale = minOf(size.width / baseWidth, size.height / baseHeight)
                        val hw = baseWidth / 2f
                        val hh = baseHeight / 2f
                        
                        // Simple Hit Test for Crop
                        if (activeOverlayMode == "Crop") {
                            val cp = evaluatedTransform.cropParams
                            val left = -hw + cp.cropLeft * baseWidth
                            val right = hw - cp.cropRight * baseWidth
                            val top = -hh + cp.cropTop * baseHeight
                            val bottom = hh - cp.cropBottom * baseHeight

                            val tX = localPos.x
                            val tY = localPos.y

                            if (kotlin.math.abs(tX - left) < (40f / scale)) dragMode = DragMode.CROP_L
                            else if (kotlin.math.abs(tX - right) < (40f / scale)) dragMode = DragMode.CROP_R
                            else if (kotlin.math.abs(tY - top) < (40f / scale)) dragMode = DragMode.CROP_T
                            else if (kotlin.math.abs(tY - bottom) < (40f / scale)) dragMode = DragMode.CROP_B
                            else dragMode = DragMode.POSITION
                        } else {
                            val hitRadius = 64f / scale
                            val cornerX = when {
                                kotlin.math.abs(localPos.x + hw) <= hitRadius -> -1f
                                kotlin.math.abs(localPos.x - hw) <= hitRadius -> 1f
                                else -> 0f
                            }
                            val cornerY = when {
                                kotlin.math.abs(localPos.y + hh) <= hitRadius -> -1f
                                kotlin.math.abs(localPos.y - hh) <= hitRadius -> 1f
                                else -> 0f
                            }
                            if (cornerX != 0f && cornerY != 0f) {
                                scaleDirection = Offset(cornerX, cornerY)
                                dragMode = DragMode.SCALE
                            } else {
                                dragMode = DragMode.POSITION
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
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
                                onLiveTransformUpdate(liveTransform)
                            }
                            DragMode.SCALE -> {
                                val params = dragStartTransform.transformParams
                                // Exponential scaling gives useful range in a short drag while
                                // keeping the image's aspect ratio; wide finite bounds avoid GL and
                                // matrix overflow without imposing a practical layer-size ceiling.
                                val relativeDrag = (
                                    deltaX * scaleDirection.x / baseWidth +
                                        deltaY * scaleDirection.y / baseHeight
                                    ) * 4f
                                val scaleFactor = kotlin.math.exp(relativeDrag).coerceIn(0.00001f, 100_000f)
                                val nextScaleX = (params.scaleX * scaleFactor).coerceIn(0.00001f, 100_000f)
                                val nextScaleY = (params.scaleY * scaleFactor).coerceIn(0.00001f, 100_000f)
                                liveTransform = dragStartTransform.copy(
                                    transformParams = params.copy(scaleX = nextScaleX, scaleY = nextScaleY)
                                )
                                onLiveTransformUpdate(liveTransform)
                            }
                            DragMode.CROP_L -> {
                                val localDeltaX = mapToCanvas(change.position, size.toSize(), evaluatedTransform).x - mapToCanvas(change.previousPosition, size.toSize(), evaluatedTransform).x
                                val cropChange = localDeltaX / baseWidth
                                val newCropL = (dragStartTransform.cropParams.cropLeft + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropRight)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropLeft = newCropL))
                                liveTransform = dragStartTransform
                                onLiveTransformUpdate(liveTransform)
                            }
                            DragMode.CROP_R -> {
                                val localDeltaX = mapToCanvas(change.position, size.toSize(), evaluatedTransform).x - mapToCanvas(change.previousPosition, size.toSize(), evaluatedTransform).x
                                val cropChange = -localDeltaX / baseWidth
                                val newCropR = (dragStartTransform.cropParams.cropRight + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropLeft)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropRight = newCropR))
                                liveTransform = dragStartTransform
                                onLiveTransformUpdate(liveTransform)
                            }
                            DragMode.CROP_T -> {
                                val localDeltaY = mapToCanvas(change.position, size.toSize(), evaluatedTransform).y - mapToCanvas(change.previousPosition, size.toSize(), evaluatedTransform).y
                                val cropChange = localDeltaY / baseHeight
                                val newCropT = (dragStartTransform.cropParams.cropTop + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropBottom)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropTop = newCropT))
                                liveTransform = dragStartTransform
                                onLiveTransformUpdate(liveTransform)
                            }
                            DragMode.CROP_B -> {
                                val localDeltaY = mapToCanvas(change.position, size.toSize(), evaluatedTransform).y - mapToCanvas(change.previousPosition, size.toSize(), evaluatedTransform).y
                                val cropChange = -localDeltaY / baseHeight
                                val newCropB = (dragStartTransform.cropParams.cropBottom + cropChange).coerceIn(0f, 1f - dragStartTransform.cropParams.cropTop)
                                dragStartTransform = dragStartTransform.copy(cropParams = dragStartTransform.cropParams.copy(cropBottom = newCropB))
                                liveTransform = dragStartTransform
                                onLiveTransformUpdate(liveTransform)
                            }
                            else -> {}
                        }
                    },
                    onDragEnd = {
                        dragMode = DragMode.NONE
                        onLiveTransformUpdate(liveTransform)
                        onUpdateClipTransform(clip, liveTransform, dragStartProject)
                    },
                    onDragCancel = {
                        dragMode = DragMode.NONE
                        onLiveTransformUpdate(initialTransform)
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
        // Matrix in compose graphics applies around origin. We must account for anchor point.
        matrix.translate(evaluatedTransform.anchorPointX * scale, evaluatedTransform.anchorPointY * scale)
        matrix.rotateZ(evaluatedTransform.rotationDegrees)
        matrix.scale(evaluatedTransform.scaleX, evaluatedTransform.scaleY)
        matrix.translate(-evaluatedTransform.anchorPointX * scale, -evaluatedTransform.anchorPointY * scale)
        
        withTransform({
            transform(matrix)
        }) {
            when (activeOverlayMode) {
                "Crop" -> drawCropOverlay(baseWidth * scale, baseHeight * scale, evaluatedTransform.cropParams)
                "Perspective" -> drawPerspectiveOverlay(baseWidth * scale, baseHeight * scale, evaluatedTransform.perspectiveParams)
                else -> {
                    drawBoundingBoxOverlay(baseWidth * scale, baseHeight * scale)
                    drawAnchorPointOverlay(evaluatedTransform.anchorPointX * scale, evaluatedTransform.anchorPointY * scale)
                }
            }
        }
    }
}
