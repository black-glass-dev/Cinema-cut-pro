package com.example.model.adjustments.engine

import androidx.media3.common.util.GlProgram
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.model.adjustments.WhiteBalanceTemperature
import kotlin.math.pow
import java.util.concurrent.ConcurrentHashMap
import com.example.timeline.media.NativeColorEngine

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object AdjustmentUniformBinder {
    private fun GlProgram.safeFloat(name: String, value: Float) { try { setFloatUniform(name, value) } catch (e: Exception) {} }
    private fun GlProgram.safeInt(name: String, value: Int) { try { setIntUniform(name, value) } catch (e: Exception) {} }
    private val matrixCache = ConcurrentHashMap<Long, FloatArray>()
    private val identity = floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f)
    private fun matrix(src: Int, dst: Int): FloatArray {
        if (src == dst) return identity
        val key = (src.toLong() shl 32) or (dst.toLong() and 0xffffffffL)
        return matrixCache.getOrPut(key) {
            requireColorMatrix(src, dst) { _, _ ->
                if (!NativeColorEngine.isAvailable) null
                else runCatching { NativeColorEngine.nativeComputeColorMatrix(src, dst) }.getOrNull()
            }
        }
    }

    /** Never substitute identity when a requested primary conversion is unsupported or failed. */
    internal fun requireColorMatrix(
        src: Int,
        dst: Int,
        compute: (Int, Int) -> FloatArray?
    ): FloatArray {
        if (src == dst) return identity.copyOf()
        val matrix = requireNotNull(compute(src, dst)) {
            "Color conversion matrix is unavailable for source primaries $src to destination primaries $dst."
        }
        require(matrix.size == 9) {
            "Color conversion matrix for source primaries $src to destination primaries $dst has ${matrix.size} values; expected 9."
        }
        return matrix
    }
    private fun ColorSpaceProfilePrimaries(value: com.example.model.adjustments.ColorSpaceProfile): Int = when(value) {
        com.example.model.adjustments.ColorSpaceProfile.REC_2020, com.example.model.adjustments.ColorSpaceProfile.REC_2020_LINEAR -> 1
        com.example.model.adjustments.ColorSpaceProfile.DCI_P3 -> 2
        com.example.model.adjustments.ColorSpaceProfile.ACES_AP0 -> 3
        com.example.model.adjustments.ColorSpaceProfile.ACES_AP1 -> 4
        com.example.model.adjustments.ColorSpaceProfile.APPLE_WIDE_GAMUT -> 6
        com.example.model.adjustments.ColorSpaceProfile.CANON_CINEMA_GAMUT -> 7
        com.example.model.adjustments.ColorSpaceProfile.ARRI_WIDE_GAMUT_3 -> 8
        com.example.model.adjustments.ColorSpaceProfile.ARRI_WIDE_GAMUT_4 -> 9
        com.example.model.adjustments.ColorSpaceProfile.SONY_SGAMUT3 -> 10
        com.example.model.adjustments.ColorSpaceProfile.SONY_SGAMUT3_CINE -> 11
        com.example.model.adjustments.ColorSpaceProfile.FUJI_FGAMUT -> 12
        com.example.model.adjustments.ColorSpaceProfile.DJI_DGAMUT -> 14
        com.example.model.adjustments.ColorSpaceProfile.RED_WIDE_GAMUT_RGB -> 15
        com.example.model.adjustments.ColorSpaceProfile.BLACKMAGIC_WIDE_GAMUT -> 16
        com.example.model.adjustments.ColorSpaceProfile.DAVINCI_WIDE_GAMUT -> 17
        else -> 0
    }
    private fun sourcePrimaries(params: VideoAdjustmentParams): Int =
        if (params.inputColorSpace != com.example.model.adjustments.ColorSpaceProfile.REC_709) {
            ColorSpaceProfilePrimaries(params.inputColorSpace)
        } else when (params.inputLogProfile) {
            com.example.model.adjustments.LogProfile.SLOG3 -> 11
            com.example.model.adjustments.LogProfile.SLOG2 -> 10
            com.example.model.adjustments.LogProfile.CLOG,
            com.example.model.adjustments.LogProfile.CLOG2,
            com.example.model.adjustments.LogProfile.CLOG3 -> 7
            com.example.model.adjustments.LogProfile.LOGC -> 8
            com.example.model.adjustments.LogProfile.DLOG,
            com.example.model.adjustments.LogProfile.DLOG_M -> 14
            com.example.model.adjustments.LogProfile.BMD_FILM -> 16
            else -> ColorSpaceProfilePrimaries(params.inputColorSpace)
        }

    private fun bypassMatrices(params: VideoAdjustmentParams): Boolean =
        params.inputLogProfile == com.example.model.adjustments.LogProfile.NONE &&
            params.inputColorSpace == com.example.model.adjustments.ColorSpaceProfile.REC_709 &&
            params.outputColorSpace == com.example.model.adjustments.ColorSpaceProfile.REC_709

    /** Preflight used by preview before publishing params to the Media3 GL thread. */
    fun validateColorTransform(
        params: VideoAdjustmentParams,
        computeMatrix: ((Int, Int) -> FloatArray?)? = null
    ) {
        if (bypassMatrices(params)) return
        val resolve = computeMatrix ?: { src: Int, dst: Int -> matrix(src, dst) }
        requireColorMatrix(sourcePrimaries(params), 17, resolve)
        requireColorMatrix(17, ColorSpaceProfilePrimaries(params.outputColorSpace), resolve)
    }

    internal fun requireColorTransformUniform(name: String, location: Int) {
        check(location >= 0) { "Required color-transform shader uniform '$name' is missing." }
    }

    private fun bindMatrix(gl: GlProgram, prefix: String, m: FloatArray, enabled: Boolean) {
        for (row in 0..2) for (col in 0..2) gl.safeFloat("u${prefix}Mat${row}${col}",m[row*3+col])
        gl.safeInt("u${prefix}MatEnabled",if(enabled)1 else 0)
    }

    fun bindUniforms(glProgram: GlProgram, params: VideoAdjustmentParams, presentationTimeUs: Long) {
        // Input Color Management
        val logTypeInt = when (params.inputLogProfile) {
            com.example.model.adjustments.LogProfile.SLOG3 -> 1
            com.example.model.adjustments.LogProfile.CLOG -> 2
            com.example.model.adjustments.LogProfile.VLOG -> 3
            com.example.model.adjustments.LogProfile.REC_2020, com.example.model.adjustments.LogProfile.REC_709 -> 4
            com.example.model.adjustments.LogProfile.SLOG2 -> 5
            com.example.model.adjustments.LogProfile.CLOG2 -> 6
            com.example.model.adjustments.LogProfile.CLOG3 -> 7
            com.example.model.adjustments.LogProfile.LOGC -> 8
            com.example.model.adjustments.LogProfile.NLOG -> 9
            com.example.model.adjustments.LogProfile.DLOG -> 10
            com.example.model.adjustments.LogProfile.BMD_FILM -> 11
            com.example.model.adjustments.LogProfile.HLG -> 12
            com.example.model.adjustments.LogProfile.PQ -> 13
            com.example.model.adjustments.LogProfile.DLOG_M -> 0
            com.example.model.adjustments.LogProfile.NONE -> when(params.inputColorSpace) {
                com.example.model.adjustments.ColorSpaceProfile.REC_2020 -> 4
                com.example.model.adjustments.ColorSpaceProfile.HLG -> 12
                com.example.model.adjustments.ColorSpaceProfile.PQ -> 13
                else -> 0
            }
        }
        glProgram.safeInt("uInputLogType", logTypeInt)
        
        val outputTargetInt = when (params.outputColorSpace) {
            com.example.model.adjustments.ColorSpaceProfile.REC_2020, com.example.model.adjustments.ColorSpaceProfile.REC_2020_LINEAR -> 1
            com.example.model.adjustments.ColorSpaceProfile.HLG -> 2
            com.example.model.adjustments.ColorSpaceProfile.PQ -> 3
            else -> 0
        }
        glProgram.safeInt("uOutputColorSpace", outputTargetInt)
        
        val toneMapInt = when (params.toneMappingMode) {
            com.example.model.adjustments.engine.ToneMappingMode.SIMPLE -> 1
            com.example.model.adjustments.engine.ToneMappingMode.FILMIC -> 2
            com.example.model.adjustments.engine.ToneMappingMode.HIGHLIGHT_ROLLOFF -> 3
            else -> 0
        }
        glProgram.safeInt("uToneMappingMode", toneMapInt)
        glProgram.safeFloat("uHighlightRolloff", params.highlightRolloff)
        val srcPrimaries = sourcePrimaries(params)
        val dstPrimaries = ColorSpaceProfilePrimaries(params.outputColorSpace)
        val bypassMatrices = bypassMatrices(params)
        val inMatrix = if (bypassMatrices) identity else matrix(srcPrimaries,17)
        val outMatrix = if (bypassMatrices) identity else matrix(17,dstPrimaries)
        bindMatrix(glProgram,"In",inMatrix,!bypassMatrices && srcPrimaries!=17)
        bindMatrix(glProgram,"Out",outMatrix,!bypassMatrices && dstPrimaries!=17)
        if (params.hasActiveColorTransform()) {
            // Color-management uniforms are correctness-critical. The legacy safe setters above
            // intentionally suppress optional adjustment uniforms, so validate and write this
            // required subset strictly rather than allowing an incomplete transform to look valid.
            fun strictInt(name: String, value: Int) {
                requireColorTransformUniform(name, glProgram.getUniformLocation(name))
                glProgram.setIntUniform(name, value)
            }
            fun strictFloat(name: String, value: Float) {
                requireColorTransformUniform(name, glProgram.getUniformLocation(name))
                glProgram.setFloatUniform(name, value)
            }
            strictInt("uInputLogType", logTypeInt)
            strictInt("uOutputColorSpace", outputTargetInt)
            strictInt("uToneMappingMode", toneMapInt)
            strictFloat("uHighlightRolloff", params.highlightRolloff)
            strictInt("uInMatEnabled", if (!bypassMatrices && srcPrimaries != 17) 1 else 0)
            strictInt("uOutMatEnabled", if (!bypassMatrices && dstPrimaries != 17) 1 else 0)
            for (row in 0..2) for (col in 0..2) {
                strictFloat("uInMat${row}${col}", inMatrix[row * 3 + col])
                strictFloat("uOutMat${row}${col}", outMatrix[row * 3 + col])
            }
        }
        glProgram.safeInt("uHslMathVersion", params.hslMathVersion.coerceIn(1, 2))
        glProgram.safeInt("uColorMathVersion", params.colorMathVersion.coerceIn(1, 2))
        val lut = params.lutId?.let { com.example.model.colorgrade.lut.LutRepository.getCachedData(it) }
        glProgram.safeInt("uLutPlacement", if (params.inputLogProfile != com.example.model.adjustments.LogProfile.NONE && params.inputLogProfile != com.example.model.adjustments.LogProfile.DLOG_M) 1 else 0)
        val min = lut?.domainMin ?: floatArrayOf(0f,0f,0f); val max = lut?.domainMax ?: floatArrayOf(1f,1f,1f)
        glProgram.safeFloat("uLutDomainMinR",min[0]); glProgram.safeFloat("uLutDomainMinG",min[1]); glProgram.safeFloat("uLutDomainMinB",min[2])
        glProgram.safeFloat("uLutDomainMaxR",max[0]); glProgram.safeFloat("uLutDomainMaxG",max[1]); glProgram.safeFloat("uLutDomainMaxB",max[2])

        // Light
        glProgram.safeFloat("uExposure", 2f.pow(params.exposureStops))
        glProgram.safeFloat("uBrightness", params.brightness)
        glProgram.safeFloat("uContrast", params.contrast)
        glProgram.safeFloat("uHighlights", params.highlights)
        glProgram.safeFloat("uShadows", params.shadows)
        glProgram.safeFloat("uWhites", params.whites)
        glProgram.safeFloat("uBlacks", params.blacks)
        glProgram.safeFloat("uFade", params.fade)
        
        // Professional Color Wheels
        glProgram.safeFloat("uLiftR", params.lift.x)
        glProgram.safeFloat("uLiftG", params.lift.y)
        glProgram.safeFloat("uLiftB", params.lift.z)
        glProgram.safeFloat("uGammaR", params.gamma.x)
        glProgram.safeFloat("uGammaG", params.gamma.y)
        glProgram.safeFloat("uGammaB", params.gamma.z)
        glProgram.safeFloat("uGainR", params.gain.x)
        glProgram.safeFloat("uGainG", params.gain.y)
        glProgram.safeFloat("uGainB", params.gain.z)
        glProgram.safeFloat("uOffsetWheelR", params.offsetWheel.x)
        glProgram.safeFloat("uOffsetWheelG", params.offsetWheel.y)
        glProgram.safeFloat("uOffsetWheelB", params.offsetWheel.z)
        
        // Skin Tone Protection
        glProgram.safeFloat("uSkinToneProtection", params.skinToneProtection)
        glProgram.safeInt("uSkinToneShowMask", if (params.skinToneShowMask) 1 else 0)
        glProgram.safeFloat("uSkinToneHueCenter", params.skinToneHueCenter)
        glProgram.safeFloat("uSkinToneHueWidth", params.skinToneHueWidth)
        
        // HSL
        val hue = params.hslHue ?: floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        glProgram.safeFloat("uHslHue0", hue[0])
        glProgram.safeFloat("uHslHue1", hue[1])
        glProgram.safeFloat("uHslHue2", hue[2])
        glProgram.safeFloat("uHslHue3", hue[3])
        glProgram.safeFloat("uHslHue4", hue[4])
        glProgram.safeFloat("uHslHue5", hue[5])
        glProgram.safeFloat("uHslHue6", hue[6])
        glProgram.safeFloat("uHslHue7", hue[7])

        val sat = params.hslSat ?: floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        glProgram.safeFloat("uHslSat0", sat[0])
        glProgram.safeFloat("uHslSat1", sat[1])
        glProgram.safeFloat("uHslSat2", sat[2])
        glProgram.safeFloat("uHslSat3", sat[3])
        glProgram.safeFloat("uHslSat4", sat[4])
        glProgram.safeFloat("uHslSat5", sat[5])
        glProgram.safeFloat("uHslSat6", sat[6])
        glProgram.safeFloat("uHslSat7", sat[7])

        val lum = params.hslLum ?: floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        glProgram.safeFloat("uHslLum0", lum[0])
        glProgram.safeFloat("uHslLum1", lum[1])
        glProgram.safeFloat("uHslLum2", lum[2])
        glProgram.safeFloat("uHslLum3", lum[3])
        glProgram.safeFloat("uHslLum4", lum[4])
        glProgram.safeFloat("uHslLum5", lum[5])
        glProgram.safeFloat("uHslLum6", lum[6])
        glProgram.safeFloat("uHslLum7", lum[7])

        // HSL Qualifier
        glProgram.safeInt("uQualEnabled", if (params.qualEnabled) 1 else 0)
        glProgram.safeFloat("uQualHueCenter", params.qualHueCenter)
        glProgram.safeFloat("uQualHueWidth", params.qualHueWidth)
        glProgram.safeFloat("uQualHueFeather", params.qualHueFeather)
        glProgram.safeFloat("uQualSatMin", params.qualSatMin)
        glProgram.safeFloat("uQualSatMax", params.qualSatMax)
        glProgram.safeFloat("uQualSatFeather", params.qualSatFeather)
        glProgram.safeFloat("uQualLumMin", params.qualLumMin)
        glProgram.safeFloat("uQualLumMax", params.qualLumMax)
        glProgram.safeFloat("uQualLumFeather", params.qualLumFeather)
        glProgram.safeInt("uQualInvert", if (params.qualInvert) 1 else 0)
        glProgram.safeInt("uQualShowMatte", if (params.qualShowMatte) 1 else 0)
        
        glProgram.safeFloat("uQualHueShift", params.qualHueShift)
        glProgram.safeFloat("uQualSat", params.qualSat)
        glProgram.safeFloat("uQualLum", params.qualLum)
        glProgram.safeFloat("uQualContrast", params.qualContrast)
        glProgram.safeFloat("uQualTemp", params.qualTemp)
        glProgram.safeFloat("uQualTint", params.qualTint)

        // Color
        glProgram.safeFloat("uSaturation", params.saturation)
        glProgram.safeFloat("uVibrance", params.vibrance)
        glProgram.safeFloat("uTemperature", WhiteBalanceTemperature.resolve(params))
        glProgram.safeFloat("uTint", params.tint)
        
        // Effects
        glProgram.safeFloat("uVignetteAmount", params.vignetteAmount)
        glProgram.safeFloat("uVignetteMidpoint", params.vignetteMidpoint)
        glProgram.safeFloat("uVignetteFeather", params.vignetteFeather)
        glProgram.safeFloat("uVignetteRoundness", params.vignetteRoundness)
        glProgram.safeFloat("uGrainAmount", params.grainAmount)
        glProgram.safeFloat("uGrainSize", params.grainSize)
        glProgram.safeFloat("uGrainRoughness", params.grainRoughness)
        glProgram.safeFloat("uTime", presentationTimeUs / 1_000_000f)
        
        // RGB Mix
        val mxR = params.rgbChannelMixer?.copyOfRange(0, 3) ?: floatArrayOf(1f, 0f, 0f)
        val mxG = params.rgbChannelMixer?.copyOfRange(3, 6) ?: floatArrayOf(0f, 1f, 0f)
        val mxB = params.rgbChannelMixer?.copyOfRange(6, 9) ?: floatArrayOf(0f, 0f, 1f)
        glProgram.safeFloat("uChannelMixerRR", mxR[0])
        glProgram.safeFloat("uChannelMixerRG", mxR[1])
        glProgram.safeFloat("uChannelMixerRB", mxR[2])
        glProgram.safeFloat("uChannelMixerGR", mxG[0])
        glProgram.safeFloat("uChannelMixerGG", mxG[1])
        glProgram.safeFloat("uChannelMixerGB", mxG[2])
        glProgram.safeFloat("uChannelMixerBR", mxB[0])
        glProgram.safeFloat("uChannelMixerBG", mxB[1])
        glProgram.safeFloat("uChannelMixerBB", mxB[2])
        
        glProgram.safeFloat("uChannelMultiplierR", params.redChannelMultiplier)
        glProgram.safeFloat("uChannelMultiplierG", params.greenChannelMultiplier)
        glProgram.safeFloat("uChannelMultiplierB", params.blueChannelMultiplier)
        
        glProgram.safeFloat("uChannelOffsetR", params.redOffset)
        glProgram.safeFloat("uChannelOffsetG", params.greenOffset)
        glProgram.safeFloat("uChannelOffsetB", params.blueOffset)
        
        // Color balance
        glProgram.safeFloat("uShadowBalanceR", params.shadowColorBalance.x)
        glProgram.safeFloat("uShadowBalanceG", params.shadowColorBalance.y)
        glProgram.safeFloat("uShadowBalanceB", params.shadowColorBalance.z)
        glProgram.safeFloat("uMidtoneBalanceR", params.midtoneColorBalance.x)
        glProgram.safeFloat("uMidtoneBalanceG", params.midtoneColorBalance.y)
        glProgram.safeFloat("uMidtoneBalanceB", params.midtoneColorBalance.z)
        glProgram.safeFloat("uHighlightBalanceR", params.highlightColorBalance.x)
        glProgram.safeFloat("uHighlightBalanceG", params.highlightColorBalance.y)
        glProgram.safeFloat("uHighlightBalanceB", params.highlightColorBalance.z)
        
        glProgram.safeFloat("uShadowLumaMin", params.shadowLumaRange[0])
        glProgram.safeFloat("uShadowLumaMax", params.shadowLumaRange[1])
        glProgram.safeFloat("uHighlightLumaMin", params.highlightLumaRange[0])
        glProgram.safeFloat("uHighlightLumaMax", params.highlightLumaRange[1])
        
        glProgram.safeFloat("uDehaze", params.dehaze)
        glProgram.safeFloat("uClarity", params.clarity)
        glProgram.safeFloat("uStructure", params.structure)
    }
}
