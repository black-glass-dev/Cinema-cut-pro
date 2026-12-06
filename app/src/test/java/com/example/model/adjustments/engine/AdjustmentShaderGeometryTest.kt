package com.example.model.adjustments.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class AdjustmentShaderGeometryTest {
    @Test
    fun textureCoordinatesUseBottomLeftOriginAndMatchTriangleStripVertexOrder() {
        assertArrayEquals(
            floatArrayOf(
                -1f, -1f, 0f, 1f,
                 1f, -1f, 0f, 1f,
                -1f,  1f, 0f, 1f,
                 1f,  1f, 0f, 1f
            ),
            AdjustmentShaderGeometry.FRAME_POSITION_VERTICES,
            0f
        )
        assertArrayEquals(
            floatArrayOf(
                0f, 0f, 0f, 1f,
                1f, 0f, 0f, 1f,
                0f, 1f, 0f, 1f,
                1f, 1f, 0f, 1f
            ),
            AdjustmentShaderGeometry.TEXTURE_COORDINATE_VERTICES,
            0f
        )
    }
}
