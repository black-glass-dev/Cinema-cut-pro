package com.example.model.adjustments.engine

import android.opengl.GLES30
import com.example.model.colorgrade.lut.LutData
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Drain stale GLES errors without allowing a broken driver/context to hang the render thread. */
internal fun drainGlErrors(getError: () -> Int, maxReads: Int = 32): Int {
    require(maxReads > 0) { "maxReads must be positive" }
    var reads = 0
    var lastError = GLES30.GL_NO_ERROR
    while (reads < maxReads) {
        lastError = getError()
        reads++
        if (lastError == GLES30.GL_NO_ERROR) return lastError
    }
    return lastError
}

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
        textureTarget = if (data.is1D) GLES30.GL_TEXTURE_2D else GLES30.GL_TEXTURE_3D
        val size = data.size
        val values = if (data.is1D) data.oneDimensionalData!! else data.cubeData
        val expected = if (data.is1D) size * 3 else size * size * size * 3
        require(values.size == expected) { "Invalid LUT payload dimensions" }
        val pixelCount = if (data.is1D) size else size * size * size
        val rgba = FloatArray(pixelCount * 4)
        for (i in 0 until expected / 3) {
            rgba[i * 4] = values[i * 3]; rgba[i * 4 + 1] = values[i * 3 + 1]
            rgba[i * 4 + 2] = values[i * 3 + 2]; rgba[i * 4 + 3] = 1f
        }
        val buffer = ByteBuffer.allocateDirect(rgba.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(rgba); position(0) }
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        texture = ids[0]
        if (texture == 0) error("OpenGL failed to allocate a LUT texture.")
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(textureTarget, texture)
        val staleErrors = drainGlErrors({ GLES30.glGetError() })
        if (staleErrors != GLES30.GL_NO_ERROR) {
            deleteTexture()
            error("OpenGL error queue did not clear before LUT upload (last error 0x${staleErrors.toString(16)}); texture was deleted.")
        }
        fun upload(format: Int) {
            buffer.position(0)
            if (data.is1D) GLES30.glTexImage2D(textureTarget, 0, format, size, 1, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, buffer)
            else GLES30.glTexImage3D(textureTarget, 0, format, size, size, size, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, buffer)
        }
        internalFormat = GLES30.GL_RGBA32F
        upload(internalFormat)
        var uploadError = GLES30.glGetError()
        if (uploadError != GLES30.GL_NO_ERROR) {
            val remainingErrors = drainGlErrors({ GLES30.glGetError() })
            if (remainingErrors != GLES30.GL_NO_ERROR) {
                deleteTexture()
                error("OpenGL error queue did not clear after RGBA32F LUT upload failure (last error 0x${remainingErrors.toString(16)}); texture was deleted.")
            }
            internalFormat = GLES30.GL_RGBA16F
            upload(internalFormat)
            uploadError = GLES30.glGetError()
        }
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (!data.is1D) GLES30.glTexParameteri(textureTarget, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        var parameterError = GLES30.glGetError()
        if (parameterError != GLES30.GL_NO_ERROR) {
            val drained = drainGlErrors({ GLES30.glGetError() })
            if (drained != GLES30.GL_NO_ERROR) {
                deleteTexture()
                error("OpenGL error queue did not clear after LUT texture parameter failure (last error 0x${drained.toString(16)}).")
            }
        }
        if (uploadError != GLES30.GL_NO_ERROR || parameterError != GLES30.GL_NO_ERROR) {
            val failedTexture = texture
            deleteTexture()
            error("Float LUT texture upload failed (0x${uploadError.toString(16)}, params 0x${parameterError.toString(16)}); texture $failedTexture was deleted.")
        }
        cacheKey = key
        return texture
    }
    fun target(): Int = textureTarget
    fun format(): Int = internalFormat
    private fun deleteTexture() { if (texture != 0) GLES30.glDeleteTextures(1, intArrayOf(texture), 0); texture = 0; cacheKey = null }
    fun release() = deleteTexture()
}
