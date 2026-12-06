package com.example.model.adjustments.engine

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import com.example.model.adjustments.VideoAdjustmentParams

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SharpenShaderProgram(
    context: Context,
    useHdr: Boolean,
    private val provider: () -> VideoAdjustmentParams
) : BaseGlShaderProgram(useHdr, 1) {

    private var glProgram: GlProgram? = null
    private var outputSize = Size.UNKNOWN
    
    init {
        try {
            glProgram = GlProgram(AdjustmentShaderSource.VERTEX_SHADER, AdjustmentShaderSource.SHARPEN_FRAGMENT_SHADER)
        } catch (e: Exception) {
            throw RuntimeException("Failed to compile shader", e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        outputSize = Size(inputWidth, inputHeight)
        return outputSize
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val glProgram = this.glProgram ?: throw VideoFrameProcessingException("Shader not initialized")
        
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("texSampler", inputTexId, 0)
            
            val params = provider()
            
            glProgram.setFloatUniform("uSharpness", params.sharpness)
            glProgram.setFloatUniform("uResolutionX", outputSize.width.toFloat())
            glProgram.setFloatUniform("uResolutionY", outputSize.height.toFloat())
            
            glProgram.setBufferAttribute("aFramePosition", AdjustmentShaderGeometry.FRAME_POSITION_VERTICES, 4)
            glProgram.setBufferAttribute("aTexCoords", AdjustmentShaderGeometry.TEXTURE_COORDINATE_VERTICES, 4)

            glProgram.bindAttributesAndUniforms()
            
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            checkGlError()
        } catch (e: Exception) {
            throw VideoFrameProcessingException("Error adjusting video frame", e)
        }
    }
    
    private fun checkGlError() {
        val errors = mutableListOf<Int>()
        var error = GLES20.glGetError()
        while (error != GLES20.GL_NO_ERROR) {
            errors += error
            error = GLES20.glGetError()
        }
        check(errors.isEmpty()) { "OpenGL error(s): ${errors.joinToString { "0x${it.toString(16)}" }}" }
    }

    override fun release() {
        super.release()
        try {
            glProgram?.delete()
        } catch (e: Exception) {
            // Ignored
        }
    }
}
