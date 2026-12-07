package com.example.model.colorgrade.lut

import com.example.model.adjustments.VideoAdjustmentParams
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PrintWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow

object LutBakeEngine {

    suspend fun bakeGradeToCube(
        params: VideoAdjustmentParams, 
        size: Int = 33, 
        destFile: File, 
        title: String = "Exported LUT"
    ): Result<Unit> = withContext(Dispatchers.Default) {
        try {
            FileOutputStream(destFile).use { fos ->
                bakeGradeToCubeStream(params, size, fos, title)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun bakeGradeToCubeStream(
        params: VideoAdjustmentParams,
        size: Int,
        outputStream: OutputStream,
        title: String
    ) {
        PrintWriter(outputStream).use { writer ->
            writer.println("TITLE \"$title\"")
            writer.println("LUT_3D_SIZE $size")
            writer.println("DOMAIN_MIN 0.0 0.0 0.0")
            writer.println("DOMAIN_MAX 1.0 1.0 1.0")
            writer.println()

            val nativeValues = if (com.example.timeline.media.NativeColorEngine.isAvailable &&
                params.inputLogProfile != com.example.model.adjustments.LogProfile.DLOG_M) runCatching {
                com.example.timeline.media.NativeColorEngine.nativeBakeGradeLut3d(
                    size, params.inputLogProfile.nativeTransferOrdinal(params.inputColorSpace),
                    params.inputColorSpace.nativePrimariesOrdinal(), params.outputColorSpace.nativePrimariesOrdinal(),
                    params.outputColorSpace.nativeTransferOrdinal(), 2.0.pow(params.exposureStops.toDouble()).toFloat(),
                    params.brightness, params.contrast,
                    when (params.toneMappingMode) { com.example.model.adjustments.engine.ToneMappingMode.SIMPLE -> 1; com.example.model.adjustments.engine.ToneMappingMode.FILMIC -> 2; com.example.model.adjustments.engine.ToneMappingMode.HIGHLIGHT_ROLLOFF -> 3; else -> 0 },
                    params.highlightRolloff
                )?.takeIf { it.size == size * size * size * 3 }
            }.getOrNull() else null
            val engine = if (nativeValues == null) CpuLutBakeProcessor(params) else null
            val step = 1.0f / (size - 1)
            var offset = 0
            for (bIdx in 0 until size) for (gIdx in 0 until size) for (rIdx in 0 until size) {
                if (nativeValues != null) {
                    writer.println("${nativeValues[offset++]} ${nativeValues[offset++]} ${nativeValues[offset++]}")
                } else {
                    val outColor = engine!!.processColor(floatArrayOf(rIdx * step, gIdx * step, bIdx * step))
                    writer.println("${outColor[0]} ${outColor[1]} ${outColor[2]}")
                }
            }
        }
    }
}

private fun com.example.model.adjustments.LogProfile.nativeTransferOrdinal(space: com.example.model.adjustments.ColorSpaceProfile): Int = when (this) {
    com.example.model.adjustments.LogProfile.SLOG3 -> 6
    com.example.model.adjustments.LogProfile.SLOG2 -> 16
    com.example.model.adjustments.LogProfile.CLOG -> 11
    com.example.model.adjustments.LogProfile.CLOG2 -> 12
    com.example.model.adjustments.LogProfile.CLOG3 -> 13
    com.example.model.adjustments.LogProfile.VLOG -> 7
    com.example.model.adjustments.LogProfile.LOGC -> 14
    com.example.model.adjustments.LogProfile.NLOG -> 19
    com.example.model.adjustments.LogProfile.DLOG -> 20
    com.example.model.adjustments.LogProfile.BMD_FILM -> 22
    else -> when (space) { com.example.model.adjustments.ColorSpaceProfile.HLG -> 4; com.example.model.adjustments.ColorSpaceProfile.PQ -> 5; com.example.model.adjustments.ColorSpaceProfile.SRGB -> 1; else -> 2 }
}
private fun com.example.model.adjustments.ColorSpaceProfile.nativePrimariesOrdinal(): Int = when (this) {
    com.example.model.adjustments.ColorSpaceProfile.REC_2020, com.example.model.adjustments.ColorSpaceProfile.REC_2020_LINEAR -> 1
    com.example.model.adjustments.ColorSpaceProfile.DCI_P3 -> 2
    com.example.model.adjustments.ColorSpaceProfile.ACES_AP0 -> 3
    com.example.model.adjustments.ColorSpaceProfile.ACES_AP1 -> 4
    else -> 0
}
private fun com.example.model.adjustments.ColorSpaceProfile.nativeTransferOrdinal(): Int = when (this) {
    com.example.model.adjustments.ColorSpaceProfile.REC_2020_LINEAR -> 0
    com.example.model.adjustments.ColorSpaceProfile.HLG -> 4
    com.example.model.adjustments.ColorSpaceProfile.PQ -> 5
    else -> 2
}

// Minimal CPU processor since exporting complex effect via CPU is very advanced.
// We map the main colors for generating the LUT.
class CpuLutBakeProcessor(private val params: VideoAdjustmentParams) {
    
    fun processColor(rgbIn: FloatArray): FloatArray {
        var r = rgbIn[0]
        var g = rgbIn[1]
        var b = rgbIn[2]
        
        fun decode(c: Float): Float {
            val p = params.inputLogProfile
            return when (p) {
                com.example.model.adjustments.LogProfile.SLOG3 -> { val cv=c*1023f; if(cv<171.2102946929f)(cv-95f)*0.01125f/(171.2102946929f-95f) else 0.19f*Math.pow(10.0,((cv-420f)/261.5f).toDouble()).toFloat()-0.01f }
                com.example.model.adjustments.LogProfile.SLOG2 -> { val u=(c-64f/1023f)/(876f/1023f); (if(u<0.030001222851889f)(u-0.030001222851889f)/3.53881278538813f else 219f*(Math.pow(10.0,((u-0.646596f)/0.432699f).toDouble()).toFloat()-0.037584f)/155f)*0.9f }
                com.example.model.adjustments.LogProfile.CLOG -> { val ire=(c*1023f-64f)/876f; (if(ire<0.0730597f)-(Math.pow(10.0,((0.0730597f-ire)/0.529136f).toDouble()).toFloat()-1f)/10.1596f else (Math.pow(10.0,((ire-0.0730597f)/0.529136f).toDouble()).toFloat()-1f)/10.1596f)*0.9f }
                com.example.model.adjustments.LogProfile.CLOG2 -> { val q=if(c<0.092864125f)-(Math.pow(10.0,((0.092864125f-c)/0.24136077f).toDouble()).toFloat()-1f)/87.099375f else (Math.pow(10.0,((c-0.092864125f)/0.24136077f).toDouble()).toFloat()-1f)/87.099375f; q*0.9f }
                com.example.model.adjustments.LogProfile.CLOG3 -> { val q=when { c<0.097465473f->-(Math.pow(10.0,((0.12783901f-c)/0.36726845f).toDouble()).toFloat()-1f)/14.98325f; c<=0.15277891f->(c-0.12512219f)/1.9754798f; else->(Math.pow(10.0,((c-0.12240537f)/0.36726845f).toDouble()).toFloat()-1f)/14.98325f }; q*0.9f }
                com.example.model.adjustments.LogProfile.VLOG -> if(c<0.181f)(c-0.125f)/5.6f else Math.pow(10.0,((c-0.598206f)/0.241514f).toDouble()).toFloat()-0.00873f
                com.example.model.adjustments.LogProfile.LOGC -> if(c<0.149657834f)(c-0.092809f)/5.367655f else (Math.pow(10.0,((c-0.385537f)/0.247190f).toDouble()).toFloat()-0.052272f)/5.555556f
                com.example.model.adjustments.LogProfile.NLOG -> if(c>452f/1023f) Math.exp(((c-619f/1023f)/(150f/1023f)).toDouble()).toFloat() else { val t=c/(650f/1023f); t*t*t-0.0075f }
                com.example.model.adjustments.LogProfile.DLOG -> if(c<=0.14f)(c-0.0929f)/6.025f else (Math.pow(10.0,((c-0.584555f)/0.256663f).toDouble()).toFloat()-0.0108f)/0.9892f
                com.example.model.adjustments.LogProfile.BMD_FILM -> if(c<0.133883783f)(c-0.092465753f)/8.283605932f else Math.exp(((c-0.530013339f)/0.086928761f).toDouble()).toFloat()-0.005494072f
                com.example.model.adjustments.LogProfile.HLG -> if(c<=0.5f)c*c/3f else (Math.exp(((c-0.55991073f)/0.17883277f).toDouble()).toFloat()+0.28466892f)/12f
                com.example.model.adjustments.LogProfile.PQ -> { val np=Math.pow(c.coerceAtLeast(0f).toDouble(),1.0/78.84375).toFloat(); Math.pow((np-0.8359375f).coerceAtLeast(0f).toDouble()/((18.8515625f-18.6875f*np).coerceAtLeast(1e-6f)),1.0/0.1593017578).toFloat() }
                else -> if(params.inputColorSpace==com.example.model.adjustments.ColorSpaceProfile.REC_2020 || params.inputLogProfile==com.example.model.adjustments.LogProfile.REC_2020 || params.inputLogProfile==com.example.model.adjustments.LogProfile.REC_709) { if(c<0.081f)c/4.5f else Math.pow(((c+0.099f)/1.099f).toDouble(),1.0/0.45).toFloat() } else c
            }
        }
        r=decode(r); g=decode(g); b=decode(b)


        // Very basic exposure & brightness
        val exposureGain = Math.pow(2.0, params.exposureStops.toDouble()).toFloat()
        r *= exposureGain
        g *= exposureGain
        b *= exposureGain
        
        r += params.brightness
        g += params.brightness
        b += params.brightness
        
        // Basic Contrast
        val contrastFactor = (1.0f + params.contrast) / (1.0f - params.contrast).coerceAtLeast(0.01f)
        r = ((r - 0.5f) * contrastFactor) + 0.5f
        g = ((g - 0.5f) * contrastFactor) + 0.5f
        b = ((b - 0.5f) * contrastFactor) + 0.5f
        
        // Tone Mapping and Output Transform
        if (params.outputColorSpace == com.example.model.adjustments.ColorSpaceProfile.REC_709) {
            when (params.toneMappingMode) {
                com.example.model.adjustments.engine.ToneMappingMode.SIMPLE -> {
                    r /= (1.0f + r)
                    g /= (1.0f + g)
                    b /= (1.0f + b)
                }
                com.example.model.adjustments.engine.ToneMappingMode.FILMIC -> {
                    fun filmic(c: Float): Float {
                        val x = Math.max(0.0f, c - 0.004f)
                        return (x * (6.2f * x + 0.5f)) / (x * (6.2f * x + 1.7f) + 0.06f)
                    }
                    r = filmic(r); g = filmic(g); b = filmic(b)
                }
                com.example.model.adjustments.engine.ToneMappingMode.HIGHLIGHT_ROLLOFF -> {
                    val thresh = 0.9f * (1f - params.highlightRolloff) + 0.5f * params.highlightRolloff
                    fun roll(c: Float) = if (c > thresh) thresh + (1f - thresh) * (1f - Math.exp((-(c - thresh) / (1f - thresh)).toDouble()).toFloat()) else c
                    r = roll(r); g = roll(g); b = roll(b)
                }
                else -> {
                    // None -> Hard clip
                    r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
                }
            }
            fun bt709(x: Float): Float { val e=x.coerceAtLeast(0f); return if(e<0.018f)4.5f*e else 1.099f*Math.pow(e.toDouble(),0.45).toFloat()-0.099f }
            r=bt709(r); g=bt709(g); b=bt709(b)
        } else if (params.outputColorSpace == com.example.model.adjustments.ColorSpaceProfile.HLG) {
            fun hlg(x: Float): Float { val e=x.coerceAtLeast(0f); return if(e<=1f/12f) kotlin.math.sqrt(3f*e) else 0.17883277f*kotlin.math.ln((12f*e-0.28466892f).coerceAtLeast(1e-6f))+0.55991073f }
            r=hlg(r); g=hlg(g); b=hlg(b)
        } else if(params.outputColorSpace==com.example.model.adjustments.ColorSpaceProfile.PQ) {
            fun pq(x: Float): Float { val y=x.coerceAtLeast(0f); val ym=Math.pow(y.toDouble(),0.1593017578).toFloat(); return Math.pow(((0.8359375f+18.8515625f*ym)/(1f+18.6875f*ym)).coerceAtLeast(0f).toDouble(),78.84375).toFloat() }
            r=pq(r); g=pq(g); b=pq(b)
        }
        return floatArrayOf(r,g,b)
    }
}
