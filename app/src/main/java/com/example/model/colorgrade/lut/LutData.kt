package com.example.model.colorgrade.lut

/** Immutable LUT payload. Public array accessors return snapshots, never mutable backing storage. */
class LutData(
    val title: String,
    val size: Int,
    domainMin: FloatArray,
    domainMax: FloatArray,
    cubeData: FloatArray,
    oneDimensionalData: FloatArray? = null
) {
    private val minValues = domainMin.copyOf()
    private val maxValues = domainMax.copyOf()
    private val cubeValues = cubeData.copyOf()
    private val oneDimensionalValues = oneDimensionalData?.copyOf()
    val domainMin: FloatArray get() = minValues.copyOf()
    val domainMax: FloatArray get() = maxValues.copyOf()
    val cubeData: FloatArray get() = cubeValues.copyOf()
    val oneDimensionalData: FloatArray? get() = oneDimensionalValues?.copyOf()
    val is1D: Boolean get() = oneDimensionalValues != null

    val contentSha256: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val values = if (is1D) oneDimensionalValues!! else cubeValues
        val input = java.nio.ByteBuffer.allocate((1 + minValues.size + maxValues.size + values.size + 1) * 4)
            .order(java.nio.ByteOrder.BIG_ENDIAN)
        input.putInt(size).putInt(if (is1D) 1 else 3)
        minValues.forEach { input.putInt(java.lang.Float.floatToIntBits(it)) }
        maxValues.forEach { input.putInt(java.lang.Float.floatToIntBits(it)) }
        values.forEach { input.putInt(java.lang.Float.floatToIntBits(it)) }
        java.security.MessageDigest.getInstance("SHA-256").digest(input.array())
            .joinToString("") { "%02x".format(it) }
    }

    override fun equals(other: Any?): Boolean = other is LutData && title == other.title && size == other.size &&
        minValues.contentEquals(other.minValues) && maxValues.contentEquals(other.maxValues) &&
        cubeValues.contentEquals(other.cubeValues) && when {
            oneDimensionalValues == null -> other.oneDimensionalValues == null
            other.oneDimensionalValues == null -> false
            else -> oneDimensionalValues.contentEquals(other.oneDimensionalValues)
        }
    override fun hashCode(): Int = (((title.hashCode() * 31 + size) * 31 + minValues.contentHashCode()) * 31 +
        maxValues.contentHashCode()) * 31 + cubeValues.contentHashCode() + (oneDimensionalValues?.contentHashCode() ?: 0)
}
