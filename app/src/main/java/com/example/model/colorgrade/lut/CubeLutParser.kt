package com.example.model.colorgrade.lut

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

object CubeLutParser {
    suspend fun parseFromUri(context: Context, uri: Uri): Result<LutData> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: error("Could not open file")
            BufferedReader(InputStreamReader(stream)).use(::parse).getOrThrow()
        }
    }

    fun parse(reader: BufferedReader): Result<LutData> = runCatching {
        var title = "Unknown LUT"
        var size3d: Int? = null
        var size1d: Int? = null
        var min = floatArrayOf(0f, 0f, 0f)
        var max = floatArrayOf(1f, 1f, 1f)
        val values = mutableListOf<FloatArray>()
        reader.useLines { lines -> lines.forEach { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            val p = line.split(Regex("\\s+"))
            when (p[0]) {
                "TITLE" -> title = line.substringAfter('"', "Unknown LUT").substringBeforeLast('"')
                "LUT_3D_SIZE" -> size3d = p.getOrNull(1)?.toIntOrNull()
                "LUT_1D_SIZE" -> size1d = p.getOrNull(1)?.toIntOrNull()
                "DOMAIN_MIN" -> if (p.size >= 4) min = floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat())
                "DOMAIN_MAX" -> if (p.size >= 4) max = floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat())
                else -> if (p.size == 3) values += floatArrayOf(p[0].toFloat(), p[1].toFloat(), p[2].toFloat())
            }
        } }
        require(min.size == 3 && max.size == 3 && min.indices.all { min[it].isFinite() && max[it].isFinite() && max[it] > min[it] }) { "Invalid LUT domain" }
        val oneCount = size1d ?: 0
        require(oneCount == 0 || oneCount >= 2) { "Invalid 1D LUT size" }
        val threeCount = size3d ?: 0
        require(threeCount == 0 || threeCount >= 2) { "Invalid 3D LUT size" }
        require(oneCount > 0 || threeCount > 0) { "No LUT size specified" }
        require(values.size == oneCount + threeCount * threeCount * threeCount) { "LUT data size mismatch" }
        val flattened = values.flatMap { it.asIterable() }.toFloatArray()
        val one = if (oneCount > 0) flattened.copyOfRange(0, oneCount * 3) else null
        val cube = if (threeCount > 0) flattened.copyOfRange(oneCount * 3, flattened.size) else FloatArray(0)
        LutData(title, if (threeCount > 0) threeCount else oneCount, min, max, cube, one)
    }
}
