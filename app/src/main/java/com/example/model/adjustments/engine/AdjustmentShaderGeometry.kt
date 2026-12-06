package com.example.model.adjustments.engine

/** Vertex order used with GL_TRIANGLE_STRIP by the preview and export shader. */
internal object AdjustmentShaderGeometry {
    // Paired vertices: lower-left, lower-right, upper-left, upper-right.
    // Media3 texture bounds use the OpenGL bottom-left origin; do not vertically flip these.
    val FRAME_POSITION_VERTICES = floatArrayOf(
        -1f, -1f, 0f, 1f,
         1f, -1f, 0f, 1f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 0f, 1f
    )
    val TEXTURE_COORDINATE_VERTICES = floatArrayOf(
        0f, 0f, 0f, 1f,
        1f, 0f, 0f, 1f,
        0f, 1f, 0f, 1f,
        1f, 1f, 0f, 1f
    )
}
