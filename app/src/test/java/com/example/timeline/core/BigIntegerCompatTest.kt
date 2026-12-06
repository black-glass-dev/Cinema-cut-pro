package com.example.timeline.core

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BigIntegerCompatTest {
    @Test
    fun acceptsLongBoundsOnApi24CompatibleConversion() {
        assertEquals(Long.MIN_VALUE, BigInteger.valueOf(Long.MIN_VALUE).longValueExactCompat())
        assertEquals(Long.MAX_VALUE, BigInteger.valueOf(Long.MAX_VALUE).longValueExactCompat())
    }

    @Test
    fun rejectsValuesOutsideLongRange() {
        assertThrows(ArithmeticException::class.java) {
            BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE).longValueExactCompat()
        }
        assertThrows(ArithmeticException::class.java) {
            BigInteger.valueOf(Long.MIN_VALUE).subtract(BigInteger.ONE).longValueExactCompat()
        }
    }
}
