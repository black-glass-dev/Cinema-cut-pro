package com.example.model.adjustments.engine

import android.opengl.EGL14
import android.opengl.GLES20
import android.opengl.GLES30
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Executes the exact production GLSL transfer functions on an EGL pbuffer. */
@RunWith(AndroidJUnit4::class)
class SLog3ProductionGlslTest {
    @Test fun productionDecodeFunctionMatchesSonyCurveVectors() {
        val egl = EglPbuffer()
        try {
            val production = AdjustmentShaderSource.FRAGMENT_SHADER
            val functions = production.substringAfter("highp float exp10f").substringBefore("vec3 toneMapFilmic")
            val earlyReturnStart = production.indexOf("if (uGradeEnabled == 0)")
            check(earlyReturnStart >= 0) { "Production shader early-return changed; review this test wrapper." }
            val openBrace = production.indexOf('{', earlyReturnStart)
            var depth = 0
            var closeBrace = -1
            for (i in openBrace until production.length) {
                if (production[i] == '{') depth++
                if (production[i] == '}' && --depth == 0) { closeBrace = i + 1; break }
            }
            check(closeBrace > openBrace) { "Could not extract production shader early-return block." }
            val earlyReturn = production.substring(earlyReturnStart, closeBrace)
            val fragment = """#version 300 es
                precision highp float;
                precision highp int;
                uniform vec3 uSignal;
                uniform int uInputLogType;
                uniform int uGradeEnabled;
                out vec4 fragColor;
                highp float exp10f$functions
                void main() {
                  vec4 color = vec4(uSignal, 1.0);
                  $earlyReturn
                  fragColor = vec4(decodeInput(color.rgb), color.a);
                }
            """
            val program = egl.program(fragment)
            GLES20.glUseProgram(program)
            val signalLocation = GLES20.glGetUniformLocation(program, "uSignal")
            val typeLocation = GLES20.glGetUniformLocation(program, "uInputLogType")
            val gradeLocation = GLES20.glGetUniformLocation(program, "uGradeEnabled")
            GLES20.glUniform1i(typeLocation, 1)
            val vao = IntArray(1)
            GLES30.glGenVertexArrays(1, vao, 0)
            GLES30.glBindVertexArray(vao[0])
            GLES20.glViewport(0, 0, 1, 1)
            val fbo = IntArray(1); val texture = IntArray(1)
            GLES30.glGenTextures(1, texture, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA32F, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_FLOAT, null)
            GLES30.glGenFramebuffers(1, fbo, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture[0], 0)
            assumeTrue("RGBA32F color attachment unavailable", GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE)
            fun render(code: Float, type: Int = 1, grade: Int = 1): Float {
                GLES20.glUniform1i(typeLocation, type)
                GLES20.glUniform1i(gradeLocation, grade)
                GLES20.glUniform3f(signalLocation, code, code, code)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3)
                val result = ByteBuffer.allocateDirect(4 * 4).order(ByteOrder.nativeOrder())
                GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, result)
                return result.asFloatBuffer().get(0)
            }
            // Sony's published S-Log3 curve: black at 95 CV, 18% at 420 CV,
            // 90% at about 597.9 CV; CV break=171.2102946929 / 1023.
            assertEquals(0.0, render(95f / 1023f).toDouble(), 3e-4)
            assertEquals(0.01125, render((171.2102946929 / 1023.0).toFloat()).toDouble(), 3e-4)
            assertEquals(0.18, render(420f / 1023f).toDouble(), 4e-4)
            assertEquals(0.9, render(597.9f / 1023f).toDouble(), 2e-3)
            assertEquals(-0.0140237, render(0f).toDouble(), 4e-4)
            assertEquals(5.38397, render(800f / 1023f).toDouble(), 4e-3)
            // Identity control: Rec.709/no Log uses decodeInput's pass-through.
            assertEquals(420f / 1023f, render(420f / 1023f, type = 0), 2e-5f)
            // Known bypass regression: user-selected S-Log3 still returns raw signal when
            // creative grading is off because this production early-return precedes decodeInput.
            assertEquals(420f / 1023f, render(420f / 1023f, type = 1, grade = 0), 2e-5f)
        } finally {
            egl.close()
        }
    }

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
                void main() {
                  vec2 p = gl_VertexID == 0 ? vec2(-1.0,-1.0) : (gl_VertexID == 1 ? vec2(3.0,-1.0) : vec2(-1.0,3.0));
                  gl_Position = vec4(p,0.0,1.0);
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
