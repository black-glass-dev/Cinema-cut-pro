package com.example.model.adjustments.engine

import android.opengl.EGL14
import android.opengl.GLES20
import android.opengl.GLES30
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/** Executes the exact production GLSL transfer functions on an EGL pbuffer. */
@RunWith(AndroidJUnit4::class)
class SLog3ProductionGlslTest {
    @Test fun completeProductionShaderSeparatesTransformAndGradeBranches() {
        val egl = EglPbuffer()
        val textures = IntArray(3)
        val framebuffer = IntArray(1)
        val outputTexture = IntArray(1)
        val vao = IntArray(1)
        var program = 0
        try {
            program = egl.program(AdjustmentShaderSource.FRAGMENT_SHADER)
            GLES20.glUseProgram(program)
            GLES30.glGenVertexArrays(1, vao, 0); GLES30.glBindVertexArray(vao[0])
            GLES20.glViewport(0, 0, 1, 1)
            GLES30.glGenTextures(1, textures, 0)
            GLES30.glGenTextures(1, outputTexture, 0)
            GLES30.glGenFramebuffers(1, framebuffer, 0)

            // Input RGBA32F texture on unit zero.
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            val inputBuffer = ByteBuffer.allocateDirect(4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA32F, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, inputBuffer)
            GLES20.glUniform1i(requiredUniform(program, "texSampler"), 0)

            // Constant 2x2x2 LUT on unit one. The constant cube makes sampling/reference exact.
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, textures[1])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            val lutValues = ByteBuffer.allocateDirect(8 * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            repeat(8) { lutValues.put(floatArrayOf(.25f, .5f, .75f, 1f)) }
            lutValues.position(0)
            GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA32F, 2, 2, 2, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, lutValues)
            GLES20.glUniform1i(requiredUniform(program, "uLutTexture"), 1)

            // Curve texture on unit two; curve switches stay off in these vectors.
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[2])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(4))
            GLES20.glUniform1i(requiredUniform(program, "uCurveTexture"), 2)

            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outputTexture[0])
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA32F, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, null)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, outputTexture[0], 0)
            assumeTrue("RGBA32F color attachment unavailable", GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE)

            fun setInt(name: String, value: Int) { GLES20.glUniform1i(requiredUniform(program, name), value) }
            fun setFloat(name: String, value: Float) { GLES20.glUniform1f(requiredUniform(program, name), value) }
            fun defaults(signal: FloatArray, grade: Boolean, transform: Boolean, logType: Int = 0) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                val pixels = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asFloatBuffer()
                pixels.put(signal); pixels.position(0)
                GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, pixels)
                setInt("uGradeEnabled", if (grade) 1 else 0)
                setInt("uColorTransformEnabled", if (transform) 1 else 0)
                setInt("uInputLogType", logType)
                setInt("uOutputColorSpace", 0)
                setInt("uToneMappingMode", 0)
                setInt("uInMatEnabled", 0); setInt("uOutMatEnabled", 0)
                setInt("uLutEnabled", 0); setInt("uLutPlacement", 0)
                setInt("uRgbCurvesEnabled", 0); setInt("uLumaCurveEnabled", 0)
                setInt("uHueCurvesEnabled", 0); setInt("uSaturationCurvesEnabled", 0)
                setInt("uQualEnabled", 0); setInt("uQualShowMatte", 0); setInt("uQualInvert", 0)
                setFloat("uExposure", 1f); setFloat("uSaturation", 1f); setFloat("uQualSat", 1f)
                setFloat("uGammaR", 1f); setFloat("uGammaG", 1f); setFloat("uGammaB", 1f)
                setFloat("uGainR", 1f); setFloat("uGainG", 1f); setFloat("uGainB", 1f)
                setFloat("uChannelMultiplierR", 1f); setFloat("uChannelMultiplierG", 1f); setFloat("uChannelMultiplierB", 1f)
                setFloat("uChannelMixerRR", 1f); setFloat("uChannelMixerRG", 0f); setFloat("uChannelMixerRB", 0f)
                setFloat("uChannelMixerGR", 0f); setFloat("uChannelMixerGG", 1f); setFloat("uChannelMixerGB", 0f)
                setFloat("uChannelMixerBR", 0f); setFloat("uChannelMixerBG", 0f); setFloat("uChannelMixerBB", 1f)
                setFloat("uShadowLumaMin", 0f); setFloat("uShadowLumaMax", .33f)
                setFloat("uHighlightLumaMin", .66f); setFloat("uHighlightLumaMax", 1f)
                setFloat("uChannelOffsetR", 0f); setFloat("uChannelOffsetG", 0f); setFloat("uChannelOffsetB", 0f)
                setFloat("uLutIntensity", 1f); setFloat("uLutSize", 2f)
                setFloat("uLutDomainMinR", 0f); setFloat("uLutDomainMinG", 0f); setFloat("uLutDomainMinB", 0f)
                setFloat("uLutDomainMaxR", 1f); setFloat("uLutDomainMaxG", 1f); setFloat("uLutDomainMaxB", 1f)
                setFloat("uResolutionX", 1f); setFloat("uResolutionY", 1f); setFloat("uTime", 0f)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
                check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Production shader draw failed with GL error" }
            }
            fun read(): FloatArray {
                val bytes = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
                GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, bytes)
                return bytes.asFloatBuffer().let { floatArrayOf(it.get(), it.get(), it.get(), it.get()) }
            }
            fun assertRgb(expected: FloatArray, tolerance: Float = 8e-4f) {
                val actual = read()
                for (i in 0..2) assertEquals("channel=$i actual=${actual.contentToString()}", expected[i], actual[i], tolerance)
            }

            val identityInput = floatArrayOf(.31f, .42f, .53f, .67f)
            defaults(identityInput, grade = false, transform = false)
            assertRgb(identityInput)
            assertEquals(identityInput[3], read()[3], 8e-4f)

            // Sony S-Log3 Technical Summary curve, followed by BT.709 output OETF.
            // Input-primary and output-primary matrices are explicitly identity in this
            // transfer-isolation vector; gamut conversion is validated separately and is not inferred here.
            val logInput = floatArrayOf(420f / 1023f, 500f / 1023f, 590f / 1023f, 1f)
            defaults(logInput, grade = false, transform = true, logType = 1)
            val linear = FloatArray(3) { sonySLog3Linear(logInput[it]) }
            val encoded = FloatArray(3) { bt709Oetf(linear[it]) }
            assertRgb(encoded)
            assertTrue("Color-only path did not decode Log", kotlin.math.abs(read()[0] - logInput[0]) > .1f)
            val doubleConverted = FloatArray(3) { bt709Oetf(sonySLog3Linear(encoded[it])) }
            assertTrue("Expected vector must distinguish single from double conversion", kotlin.math.abs(encoded[0] - doubleConverted[0]) > .03f)

            // Creative-only saturation=0 on Rec.709 input; expected result is neutral luma.
            val creativeInput = floatArrayOf(.8f, .3f, .1f, 1f)
            defaults(creativeInput, grade = true, transform = false)
            setFloat("uSaturation", 0f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
            val luma = .2126f * .8f + .7152f * .3f + .0722f * .1f
            assertRgb(floatArrayOf(luma, luma, luma))

            // Both switches: Log decode happens once, then neutral-luma creative grade, then output OETF.
            defaults(logInput, grade = true, transform = true, logType = 1)
            setFloat("uSaturation", 0f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
            val linearLuma = .2126f * linear[0] + .7152f * linear[1] + .0722f * linear[2]
            assertRgb(floatArrayOf(bt709Oetf(linearLuma), bt709Oetf(linearLuma), bt709Oetf(linearLuma)))

            // Required conversion with the production simple tone-map branch.
            defaults(floatArrayOf(.8f, .8f, .8f, 1f), grade = false, transform = true, logType = 4)
            setInt("uToneMappingMode", 1)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
            val rec709Linear = bt709Eotf(.8f)
            val mapped = rec709Linear / (1f + rec709Linear)
            assertRgb(floatArrayOf(bt709Oetf(mapped), bt709Oetf(mapped), bt709Oetf(mapped)))

            // LUT creative branch uses the same actual production fragment shader and a constant 3D LUT.
            defaults(creativeInput, grade = true, transform = false)
            setInt("uLutEnabled", 1)
            setFloat("uLutIntensity", 1f)
            setFloat("uLutSize", 2f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
            assertRgb(floatArrayOf(.25f, .5f, .75f))
        } finally {
            if (program != 0) GLES20.glDeleteProgram(program)
            GLES30.glDeleteVertexArrays(1, vao, 0)
            GLES30.glDeleteFramebuffers(1, framebuffer, 0)
            GLES30.glDeleteTextures(3, textures, 0)
            GLES30.glDeleteTextures(1, outputTexture, 0)
            egl.close()
        }
    }

    private fun requiredUniform(program: Int, name: String): Int = GLES20.glGetUniformLocation(program, name).also {
        check(it >= 0) { "Production shader is missing required uniform $name" }
    }

    private fun sonySLog3Linear(signal: Float): Float {
        val code = signal * 1023f
        return if (code < 171.2102946929f) (code - 95f) * .01125f / (171.2102946929f - 95f)
        else .19f * 10f.pow((code - 420f) / 261.5f) - .01f
    }

    private fun bt709Oetf(linear: Float): Float = if (linear < .018f) 4.5f * linear else 1.099f * linear.pow(.45f) - .099f
    private fun bt709Eotf(signal: Float): Float = if (signal < .081f) signal / 4.5f else ((signal + .099f) / 1.099f).pow(1f / .45f)

    private class EglPbuffer {
        private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private val config: android.opengl.EGLConfig
        private val context: android.opengl.EGLContext
        private val surface: android.opengl.EGLSurface
        val vertexShader: Int
        init {
            assumeTrue("EGL display unavailable", display != EGL14.EGL_NO_DISPLAY)
            val versions = IntArray(2)
            assumeTrue("EGL initialization failed", EGL14.eglInitialize(display, versions, 0, versions, 1))
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val count = IntArray(1)
            val attrs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x0040, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
            assumeTrue("No GLES3 pbuffer config", EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0)
            config = requireNotNull(configs[0])
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            assumeTrue("GLES3 context creation failed", context != EGL14.EGL_NO_CONTEXT)
            surface = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            assumeTrue("Pbuffer creation failed", surface != EGL14.EGL_NO_SURFACE)
            assumeTrue("Could not make EGL context current", EGL14.eglMakeCurrent(display, surface, surface, context))
            vertexShader = shader(GLES20.GL_VERTEX_SHADER, """#version 300 es
                out vec2 vTexCoords;
                void main() {
                  vec2 p = gl_VertexID == 0 ? vec2(-1.0,-1.0) : (gl_VertexID == 1 ? vec2(3.0,-1.0) : vec2(-1.0,3.0));
                  gl_Position = vec4(p,0.0,1.0);
                  vTexCoords = vec2(0.5);
                }
            """)
        }
        fun program(fragment: String): Int {
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, vertexShader)
            GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fragment))
            GLES20.glLinkProgram(p)
            val status = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(p) }
            return p
        }
        private fun shader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type); GLES20.glShaderSource(shader, source); GLES20.glCompileShader(shader)
            val ok = IntArray(1); GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
            return shader
        }
        fun close() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context); EGL14.eglTerminate(display)
        }
    }
}
