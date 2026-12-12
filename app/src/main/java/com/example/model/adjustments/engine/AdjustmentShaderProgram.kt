package com.example.model.adjustments.engine

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLES30
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.model.colorgrade.CurveParams
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AdjustmentShaderProgram(
    context: Context,
    useHdr: Boolean,
    private val provider: () -> VideoAdjustmentParams,
    private val frameParamsProvider: ((presentationTimeUs: Long) -> VideoAdjustmentParams)? = null,
    private val previewFailureFallback: Boolean = false
) : BaseGlShaderProgram(useHdr, 1) {

    private var glProgram: GlProgram? = null
    private var outputSize: Size = Size(0, 0)
    private var curveTextureId = 0
    private var dummyLut3dTexId = 0
    private var uploadedCurves: CurveParams? = null
    var activePrecisionTier: PrecisionTier = PrecisionTier.SDR8_FALLBACK
        private set
    private var precisionProbed = false

    /** Render-target capability probe result, not a guarantee of end-to-end frame precision. */
    enum class PrecisionTier { FP32, FP16, SDR8_FALLBACK, UNKNOWN }

    companion object {
        private val _latestPrecisionTier = MutableStateFlow<PrecisionTier?>(null)
        val latestPrecisionTier: StateFlow<PrecisionTier?> = _latestPrecisionTier.asStateFlow()
        private val _lastShaderError = MutableStateFlow<String?>(null)
        val lastShaderError: StateFlow<String?> = _lastShaderError.asStateFlow()
    }

    private fun probePrecisionTier() {
        if (precisionProbed) return
        precisionProbed = true
        val contextCurrent = android.opengl.EGL14.eglGetCurrentContext() != android.opengl.EGL14.EGL_NO_CONTEXT
        if (!contextCurrent) {
            activePrecisionTier = PrecisionTier.UNKNOWN
            _latestPrecisionTier.value = PrecisionTier.UNKNOWN
            return
        }
        val version = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
        val supportsFloat = version.contains("OpenGL ES 3.2") || extensions.contains("GL_EXT_color_buffer_float")
        val texture = IntArray(1)
        val framebuffer = IntArray(1)
        val previousFramebuffer = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, previousFramebuffer, 0)
        val previousTexture = IntArray(1)
        val previousActiveTexture = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_TEXTURE_BINDING_2D, previousTexture, 0)
        GLES30.glGetIntegerv(GLES30.GL_ACTIVE_TEXTURE, previousActiveTexture, 0)
        GLES30.glGenTextures(1, texture, 0)
        GLES30.glGenFramebuffers(1, framebuffer, 0)
        var probeFailure: Throwable? = null
        try {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
            fun complete(internalFormat: Int, format: Int, type: Int): Boolean {
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFormat, 4, 4, 0, format, type, null)
                GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture[0], 0)
                return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
            }
            activePrecisionTier = when {
                supportsFloat && complete(GLES30.GL_RGBA32F, GLES30.GL_RGBA, GLES30.GL_FLOAT) -> PrecisionTier.FP32
                complete(GLES30.GL_RGBA16F, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT) -> PrecisionTier.FP16
                complete(GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE) -> PrecisionTier.SDR8_FALLBACK
                else -> PrecisionTier.SDR8_FALLBACK
            }
            _latestPrecisionTier.value = activePrecisionTier
        } catch (failure: Throwable) {
            probeFailure = failure
            activePrecisionTier = PrecisionTier.UNKNOWN
            _latestPrecisionTier.value = PrecisionTier.UNKNOWN
            throw failure
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, previousFramebuffer[0])
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            GLES30.glDeleteFramebuffers(1, framebuffer, 0)
            GLES30.glDeleteTextures(1, texture, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, previousTexture[0])
            GLES30.glActiveTexture(previousActiveTexture[0])
            val cleanup = drainGlErrorQueue({ GLES20.glGetError() }, GLES20.GL_NO_ERROR)
            try {
                requireHealthyGlProbe("precision probe cleanup", true, cleanup)
            } catch (cleanupFailure: Throwable) {
                activePrecisionTier = PrecisionTier.UNKNOWN
                _latestPrecisionTier.value = PrecisionTier.UNKNOWN
                val originalFailure = probeFailure
                if (originalFailure != null) originalFailure.addSuppressed(cleanupFailure) else throw cleanupFailure
            }
        }
    }

    private fun ensureDummyLut3d(): Int {
        if (dummyLut3dTexId == 0) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            dummyLut3dTexId = ids[0]
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, dummyLut3dTexId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
            val identity = ByteBuffer.allocateDirect(4).put(byteArrayOf(0, 0, 0, -1)).apply { position(0) }
            GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8, 1, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, identity)
        }
        return dummyLut3dTexId
    }
    private val lutTextureManager = LutTextureManager()
    
    init {
        try {
            glProgram = GlProgram(AdjustmentShaderSource.VERTEX_SHADER, AdjustmentShaderSource.FRAGMENT_SHADER)
            _lastShaderError.value = null
        } catch (e: Exception) {
            _lastShaderError.value = "Shader initialization failed: ${e.message ?: e.javaClass.simpleName}"
            throw RuntimeException("Failed to compile shader", e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        probePrecisionTier()
        outputSize = Size(inputWidth, inputHeight)
        return outputSize
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (activePrecisionTier == PrecisionTier.UNKNOWN) {
            throw VideoFrameProcessingException("GL render-target probe failed or context was unavailable; refusing to render as healthy")
        }
        val glProgram = this.glProgram ?: run {
            val error = "Shader not initialized"
            _lastShaderError.value = error
            throw VideoFrameProcessingException(error)
        }
        
        var lut3dTexture = 0
        var colorTransformFallbackDiagnostic: String? = null
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("texSampler", inputTexId, 0)

            val params = frameParamsProvider?.invoke(presentationTimeUs) ?: provider()
            val gradeEnabled = params.hasActiveCreativeGrade()
            val colorTransformEnabled = params.hasActiveColorTransform()
            glProgram.setIntUniform("uGradeEnabled", if (gradeEnabled) 1 else 0)
            glProgram.setIntUniform("uColorTransformEnabled", if (colorTransformEnabled) 1 else 0)

            if (gradeEnabled || colorTransformEnabled) {
                try {
                    AdjustmentUniformBinder.bindUniforms(glProgram, params, presentationTimeUs)
                } catch (failure: Exception) {
                    val message = "Color transform uniforms/matrix unavailable: ${failure.message ?: failure.javaClass.simpleName}"
                    if (!previewFailureFallback) throw failure
                    // Preview remains watchable, but do not present a partially transformed or
                    // partially graded frame as correct. The production shader's early return
                    // copies the original input when both stage switches are disabled.
                    glProgram.setIntUniform("uColorTransformEnabled", 0)
                    glProgram.setIntUniform("uGradeEnabled", 0)
                    colorTransformFallbackDiagnostic = "Preview color effect bypassed for this frame; source shown ungraded. $message"
                }
            }
            if (gradeEnabled) {
                glProgram.setFloatUniform("uSharpness", params.sharpness)
                glProgram.setFloatUniform("uResolutionX", outputSize.width.coerceAtLeast(1).toFloat())
                glProgram.setFloatUniform("uResolutionY", outputSize.height.coerceAtLeast(1).toFloat())

                val curveMask = VideoCurveTextureData.enabledMask(params.curves)
                glProgram.setIntUniform("uRgbCurvesEnabled", if ((curveMask and VideoCurveTextureData.RGB_CURVES) != 0) 1 else 0)
                glProgram.setIntUniform("uLumaCurveEnabled", if ((curveMask and VideoCurveTextureData.LUMA_CURVE) != 0) 1 else 0)
                glProgram.setIntUniform("uHueCurvesEnabled", if ((curveMask and VideoCurveTextureData.HUE_CURVES) != 0) 1 else 0)
                glProgram.setIntUniform("uSaturationCurvesEnabled", if ((curveMask and VideoCurveTextureData.SATURATION_CURVES) != 0) 1 else 0)

                val lutData = params.lutId?.let { com.example.model.colorgrade.lut.LutRepository.getCachedData(it) }
                val lutTexId = lutTextureManager.bindLutTexture(lutData)
                if (lutTexId != -1 && lutData != null && !lutData.is1D) {
                    lut3dTexture = lutTexId
                    glProgram.setIntUniform("uLutEnabled", 1)
                    glProgram.setFloatUniform("uLutIntensity", params.lutIntensity)
                    glProgram.setFloatUniform("uLutSize", lutData.size.toFloat())
                } else {
                    glProgram.setIntUniform("uLutEnabled", 0)
                }

                if (curveMask != 0) ensureCurveTexture(params.curves)
            }

            val activeLut3dTex = if (lut3dTexture != 0) lut3dTexture else ensureDummyLut3d()
            val activeCurveTex = if (curveTextureId != 0) curveTextureId else inputTexId
            if (glProgram.getUniformLocation("uLutTexture") >= 0) {
                glProgram.setSamplerTexIdUniform("uLutTexture", activeLut3dTex, 1)
            }
            if (glProgram.getUniformLocation("uCurveTexture") >= 0) {
                glProgram.setSamplerTexIdUniform("uCurveTexture", activeCurveTex, 2)
            }

            glProgram.setBufferAttribute("aFramePosition", AdjustmentShaderGeometry.FRAME_POSITION_VERTICES, 4)
            glProgram.setBufferAttribute("aTexCoords", AdjustmentShaderGeometry.TEXTURE_COORDINATE_VERTICES, 4)

            glProgram.bindAttributesAndUniforms()
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, activeLut3dTex)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            checkGlError()
            _lastShaderError.value = colorTransformFallbackDiagnostic
        } catch (e: Exception) {
            _lastShaderError.value = "Frame shader error: ${e.message ?: e.javaClass.simpleName}"
            throw VideoFrameProcessingException("Error adjusting video frame", e)
        }
    }
    

    private fun checkGlError() {
        val result = drainGlErrorQueue({ GLES20.glGetError() }, GLES20.GL_NO_ERROR)
        check(result.drained && result.errorCodes.isEmpty()) {
            "OpenGL error(s): ${result.errorCodes.joinToString { "0x${it.toString(16)}" }}; " +
                "drained=${result.drained}; reads=${result.reads}; contextLost=${result.errorCodes.any { it == 0x0507 }}"
        }
    }

    private fun ensureCurveTexture(curves: CurveParams): Int {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        if (curveTextureId == 0) {
            val textureIds = IntArray(1)
            GLES20.glGenTextures(1, textureIds, 0)
            curveTextureId = textureIds[0]
            check(curveTextureId != 0) { "Could not allocate the color-curve lookup texture" }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, curveTextureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, curveTextureId)
        if (uploadedCurves != curves) {
            val bytes = VideoCurveTextureData.createRgbaLut(curves)
            val pixels = ByteBuffer.allocateDirect(bytes.size).apply {
                put(bytes)
                position(0)
            }
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_RGBA,
                VideoCurveTextureData.WIDTH,
                VideoCurveTextureData.HEIGHT,
                0,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                pixels
            )
            uploadedCurves = curves
        }
        checkGlError()
        return curveTextureId
    }

    override fun release() {
        super.release()
        try {
            if (curveTextureId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(curveTextureId), 0)
                curveTextureId = 0
                uploadedCurves = null
            }
            if (dummyLut3dTexId != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(dummyLut3dTexId), 0)
                dummyLut3dTexId = 0
            }
            lutTextureManager.release()
            glProgram?.delete()
        } catch (e: Exception) {
            // Ignored
        }
    }
}
