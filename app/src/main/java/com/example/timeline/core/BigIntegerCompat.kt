package com.example.timeline.core

import java.math.BigInteger

/** API-24-safe equivalent of BigInteger.longValueExact(), introduced to Android later. */
internal fun BigInteger.longValueExactCompat(): Long {
    val value = toLong()
    if (BigInteger.valueOf(value) != this) {
        throw ArithmeticException("BigInteger value is outside the Long range")
    }
    return value
}
