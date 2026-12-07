package com.example.model.adjustments.engine

import android.opengl.GLES30
import com.example.model.colorgrade.lut.LutData
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Per-program float 3D LUT texture cache. Nearest filtering is intentional: shader tetrahedra fetch texels. */
class LutTextureManager {
    private var cacheKey: String? = null
    private var texture = 0
    private var textureTarget = GLES30.GL_TEXTURE_3D
    private var internalFormat = GLES30.GL_RGBA32F
    fun bindLutTexture(data: LutData?): Int {
        if (data == null) { deleteTexture(); return -1 }
        val key = "${data.contentSha256}:${data.size}:${data.domainMin.contentHashCode()}:${data.domainMax.contentHashCode()}:${data.is1D}:float"
        if (cacheKey == key && texture != 0) return texture
        deleteTexture()
        cacheKey = key
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        texture = ids[0]
        textureTarget = if (data.is1D) GLES30.GL_TEXTURE_2D else GLES30.GL_TEXTURE_3D
        val size = data.size
        val values = if (data.is1D) data.oneDimensionalData!! else data.cubeData
        val expected = if (data.is1D) size * 3 else size * size * size * 3
        require(values.size == expected) { "Invalid LUT payload dimensions" }
        val rgba = FloatArray(size * if (data.is1D) 1 else size * size * 4)
        for (i in 0 until expected / 3) {
            rgba[i * 4] = values[i * 3]; rgba[i * 4 + 1] = values[i * 3 + 1]
            rgba[i * 4 + 2] = values[i * 3 + 2]; rgba[i * 4 + 3] = 1f
        }
        val buffer = ByteBuffer.allocateDirect(rgba.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(rgba); position(0) }
        GLES30.glBindTexture(textureTarget, texture)
        internalFormat = GLES30.GL_RGBA32F
        var err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) { internalFormat = GLES30.GL_RGBA16F; while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { } }
        if (data.is1D) GLES30.glTexImage2D(textureTarget, 0, internalFormat, size, 1, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, buffer)
        else GLES30.glTexImage3D(textureTarget, 0, internalFormat, size, size, size, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, buffer)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (!data.is1D) GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Float LUT texture upload failed" }
        return texture
    }
    fun target(): Int = textureTarget
    fun format(): Int = internalFormat
    private fun deleteTexture() { if (texture != 0) GLES30.glDeleteTextures(1, intArrayOf(texture), 0); texture = 0; cacheKey = null }
    fun release() = deleteTexture()
}
