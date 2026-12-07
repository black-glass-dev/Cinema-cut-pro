package com.example.model.colorgrade.lut

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LutDataImmutabilityTest {
    @Test fun constructorAndGettersDefensivelyCopyArrays() {
        val min = floatArrayOf(-1f, 0f, 0f)
        val max = floatArrayOf(2f, 1f, 1f)
        val values = floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)
        val lut = LutData("1D", 2, min, max, FloatArray(0), values)
        min[0] = 99f; values[0] = 99f
        assertArrayEquals(floatArrayOf(-1f, 0f, 0f), lut.domainMin, 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f), lut.oneDimensionalData!!, 0f)
        val exposed = lut.oneDimensionalData!!; exposed[0] = 42f
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f), lut.oneDimensionalData!!, 0f)
        assertTrue(lut.is1D)
    }

    @Test fun parserNormalizesOneAndThreeDimensionalDomains() {
        val one = CubeLutParser.parse(java.io.BufferedReader(java.io.StringReader("""
            LUT_1D_SIZE 2
            DOMAIN_MIN -1 0 0
            DOMAIN_MAX 2 1 1
            0 0.2 0.4
            1 0.8 0.6
        """.trimIndent()))).getOrThrow()
        assertTrue(one.is1D)
        assertArrayEquals(floatArrayOf(-1f, 0f, 0f), one.domainMin, 0f)
        val cubeText = "LUT_3D_SIZE 2\nDOMAIN_MIN -1 -1 -1\nDOMAIN_MAX 1 1 1\n" +
            (0 until 8).joinToString("\n") { "0.5 0.5 0.5" }
        val cube = CubeLutParser.parse(java.io.BufferedReader(java.io.StringReader(cubeText))).getOrThrow()
        assertFalse(cube.is1D)
        assertArrayEquals(floatArrayOf(-1f, -1f, -1f), cube.domainMin, 0f)
        assertTrue(cube.contentSha256.isNotBlank())
    }
}
