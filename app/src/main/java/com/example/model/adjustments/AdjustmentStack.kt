package com.example.model.adjustments

import com.example.model.colorgrade.CurveParams
import com.example.model.colorgrade.CurvePoint
import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.reflect.KProperty1
import kotlin.reflect.full.memberProperties

@Serializable
data class AdjustmentStack(
    val stackId: String,
    val targetType: TargetType,
    val targetId: String,
    val enabled: Boolean = true,
    val params: VideoAdjustmentParams = VideoAdjustmentParams.default(),
    val keyframes: List<AdjustmentKeyframe> = emptyList(),
    val blendMode: String = "NORMAL",
    val opacity: Float = 1f,
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis()
) {

    fun resetParam(paramName: String): AdjustmentStack {
        // Reflection could be slow, but for data model, we can map common strings or just generate a new copy
        val defaultParams = VideoAdjustmentParams.default()
        val newParams = when (paramName) {
            "exposureStops" -> params.copy(exposureStops = defaultParams.exposureStops)
            "brightness" -> params.copy(brightness = defaultParams.brightness)
            "contrast" -> params.copy(contrast = defaultParams.contrast)
            "highlights" -> params.copy(highlights = defaultParams.highlights)
            "shadows" -> params.copy(shadows = defaultParams.shadows)
            "whites" -> params.copy(whites = defaultParams.whites)
            "blacks" -> params.copy(blacks = defaultParams.blacks)
            "fade" -> params.copy(fade = defaultParams.fade)
            "saturation" -> params.copy(saturation = defaultParams.saturation)
            "gamma" -> params.copy(gamma = defaultParams.gamma)
            "vibrance" -> params.copy(vibrance = defaultParams.vibrance)
            "temperature" -> params.copy(temperature = defaultParams.temperature)
            "temperatureKelvin" -> params.copy(temperatureKelvin = defaultParams.temperatureKelvin)
            "tint" -> params.copy(tint = defaultParams.tint)
            "sharpness" -> params.copy(sharpness = defaultParams.sharpness)
            "clarity" -> params.copy(clarity = defaultParams.clarity)
            "structure" -> params.copy(structure = defaultParams.structure)
            "dehaze" -> params.copy(dehaze = defaultParams.dehaze)
            "grainAmount" -> params.copy(grainAmount = defaultParams.grainAmount)
            "grainSize" -> params.copy(grainSize = defaultParams.grainSize)
            "grainRoughness" -> params.copy(grainRoughness = defaultParams.grainRoughness)
            "vignetteAmount" -> params.copy(vignetteAmount = defaultParams.vignetteAmount)
            "vignetteMidpoint" -> params.copy(vignetteMidpoint = defaultParams.vignetteMidpoint)
            "vignetteFeather" -> params.copy(vignetteFeather = defaultParams.vignetteFeather)
            "vignetteRoundness" -> params.copy(vignetteRoundness = defaultParams.vignetteRoundness)
            "shadowColorBalance" -> params.copy(shadowColorBalance = defaultParams.shadowColorBalance)
            "midtoneColorBalance" -> params.copy(midtoneColorBalance = defaultParams.midtoneColorBalance)
            "highlightColorBalance" -> params.copy(highlightColorBalance = defaultParams.highlightColorBalance)
            "redChannelMultiplier" -> params.copy(redChannelMultiplier = defaultParams.redChannelMultiplier)
            "greenChannelMultiplier" -> params.copy(greenChannelMultiplier = defaultParams.greenChannelMultiplier)
            "blueChannelMultiplier" -> params.copy(blueChannelMultiplier = defaultParams.blueChannelMultiplier)
            "redOffset" -> params.copy(redOffset = defaultParams.redOffset)
            "greenOffset" -> params.copy(greenOffset = defaultParams.greenOffset)
            "blueOffset" -> params.copy(blueOffset = defaultParams.blueOffset)
            "rgbChannelMixer" -> params.copy(rgbChannelMixer = defaultParams.rgbChannelMixer)
            else -> params
        }

        // Remove keyframes for this param as well when resetting
        val newKeyframes = keyframes.filter { it.parameterId != paramName }

        return this.copy(
            params = newParams,
            keyframes = newKeyframes,
            modifiedAt = System.currentTimeMillis()
        )
    }

    fun resetAll(): AdjustmentStack {
        return this.copy(
            params = VideoAdjustmentParams.default(),
            keyframes = emptyList(),
            modifiedAt = System.currentTimeMillis()
        )
    }

    fun updateParam(paramId: String, value: Float): AdjustmentStack {
        val newParams = applyParamChange(this.params, paramId, value)
        return this.copy(
            params = AdjustmentValidation.clampAll(newParams),
            modifiedAt = System.currentTimeMillis()
        )
    }

    fun applyPreset(preset: AdjustmentPreset): AdjustmentStack {
        return this.copy(
            params = preset.params, // Should probably apply validation/clamping
            modifiedAt = System.currentTimeMillis()
        )
    }

    fun copyParams(otherStack: AdjustmentStack): AdjustmentStack {
        return this.copy(
            params = otherStack.params,
            keyframes = otherStack.keyframes.toList(),
            modifiedAt = System.currentTimeMillis()
        )
    }

    fun mergeWithAdjustmentLayer(layerStack: AdjustmentStack): VideoAdjustmentParams {
        val alpha = layerStack.opacity.coerceIn(0f, 1f)
        if (alpha == 0f || !layerStack.enabled) return params
        val base = params
        val overlay = layerStack.params
        return base.copy(
            exposureStops = blendScalar(base.exposureStops, overlay.exposureStops, 0f, alpha),
            brightness = blendScalar(base.brightness, overlay.brightness, 0f, alpha),
            contrast = blendScalar(base.contrast, overlay.contrast, 0f, alpha),
            highlights = blendScalar(base.highlights, overlay.highlights, 0f, alpha),
            shadows = blendScalar(base.shadows, overlay.shadows, 0f, alpha),
            whites = blendScalar(base.whites, overlay.whites, 0f, alpha),
            blacks = blendScalar(base.blacks, overlay.blacks, 0f, alpha),
            fade = blendScalar(base.fade, overlay.fade, 0f, alpha),
            saturation = base.saturation * (1f + (overlay.saturation - 1f) * alpha),
            vibrance = blendScalar(base.vibrance, overlay.vibrance, 0f, alpha),
            temperature = blendScalar(base.temperature, overlay.temperature, 0f, alpha),
            temperatureKelvin = blendNullableScalar(base.temperatureKelvin, overlay.temperatureKelvin, alpha),
            tint = blendScalar(base.tint, overlay.tint, 0f, alpha),
            sharpness = blendScalar(base.sharpness, overlay.sharpness, 0f, alpha),
            clarity = blendScalar(base.clarity, overlay.clarity, 0f, alpha),
            structure = blendScalar(base.structure, overlay.structure, 0f, alpha),
            dehaze = blendScalar(base.dehaze, overlay.dehaze, 0f, alpha),
            grainAmount = blendScalar(base.grainAmount, overlay.grainAmount, 0f, alpha),
            grainSize = blendScalar(base.grainSize, overlay.grainSize, 0.5f, alpha),
            grainRoughness = blendScalar(base.grainRoughness, overlay.grainRoughness, 0.5f, alpha),
            vignetteAmount = blendScalar(base.vignetteAmount, overlay.vignetteAmount, 0f, alpha),
            vignetteMidpoint = blendScalar(base.vignetteMidpoint, overlay.vignetteMidpoint, 0.5f, alpha),
            vignetteFeather = blendScalar(base.vignetteFeather, overlay.vignetteFeather, 0.5f, alpha),
            vignetteRoundness = blendScalar(base.vignetteRoundness, overlay.vignetteRoundness, 0f, alpha),
            lift = blendVector(base.lift, overlay.lift, Vector3.ZERO, alpha),
            gamma = blendVector(base.gamma, overlay.gamma, Vector3.ONE, alpha),
            gain = blendVector(base.gain, overlay.gain, Vector3.ONE, alpha),
            offsetWheel = blendVector(base.offsetWheel, overlay.offsetWheel, Vector3.ZERO, alpha),
            skinToneProtection = blendScalar(base.skinToneProtection, overlay.skinToneProtection, 0f, alpha),
            skinToneShowMask = if (alpha >= 0.5f) overlay.skinToneShowMask else base.skinToneShowMask,
            skinToneHueCenter = blendScalar(base.skinToneHueCenter, overlay.skinToneHueCenter, 0.083f, alpha),
            skinToneHueWidth = blendScalar(base.skinToneHueWidth, overlay.skinToneHueWidth, 0.05f, alpha),
            shadowColorBalance = blendVector(base.shadowColorBalance, overlay.shadowColorBalance, Vector3.ZERO, alpha),
            midtoneColorBalance = blendVector(base.midtoneColorBalance, overlay.midtoneColorBalance, Vector3.ZERO, alpha),
            highlightColorBalance = blendVector(base.highlightColorBalance, overlay.highlightColorBalance, Vector3.ZERO, alpha),
            shadowLumaRange = blendArray(base.shadowLumaRange, overlay.shadowLumaRange, floatArrayOf(0f, 0.33f), alpha),
            midtoneLumaRange = blendArray(base.midtoneLumaRange, overlay.midtoneLumaRange, floatArrayOf(0.33f, 0.66f), alpha),
            highlightLumaRange = blendArray(base.highlightLumaRange, overlay.highlightLumaRange, floatArrayOf(0.66f, 1.0f), alpha),
            inputLogType = if (alpha >= 0.5f) overlay.inputLogType else base.inputLogType,
            hslHue = blendNullableArray(base.hslHue, overlay.hslHue, FloatArray(8), alpha),
            hslSat = blendNullableArray(base.hslSat, overlay.hslSat, FloatArray(8), alpha),
            hslLum = blendNullableArray(base.hslLum, overlay.hslLum, FloatArray(8), alpha),
            curves = blendCurves(base.curves, overlay.curves, alpha),
            // The base owns the compatibility mode so a modern overlay cannot silently reinterpret
            // legacy HSL/curve data already present on the target clip.
            hslMathVersion = base.hslMathVersion,
            colorMathVersion = base.colorMathVersion,
            lutId = if (alpha >= 0.5f) overlay.lutId else base.lutId,
            lutIntensity = blendScalar(base.lutIntensity, overlay.lutIntensity, 1f, alpha),
            inputLogProfile = if (alpha >= 0.5f) overlay.inputLogProfile else base.inputLogProfile,
            inputColorSpace = if (alpha >= 0.5f) overlay.inputColorSpace else base.inputColorSpace,
            outputColorSpace = if (alpha >= 0.5f) overlay.outputColorSpace else base.outputColorSpace,
            toneMappingMode = if (alpha >= 0.5f) overlay.toneMappingMode else base.toneMappingMode,
            highlightRolloff = blendScalar(base.highlightRolloff, overlay.highlightRolloff, 0f, alpha),
            qualEnabled = if (alpha >= 0.5f) overlay.qualEnabled else base.qualEnabled,
            qualHueCenter = blendScalar(base.qualHueCenter, overlay.qualHueCenter, 0.5f, alpha),
            qualHueWidth = blendScalar(base.qualHueWidth, overlay.qualHueWidth, 0.1f, alpha),
            qualHueFeather = blendScalar(base.qualHueFeather, overlay.qualHueFeather, 0.05f, alpha),
            qualSatMin = blendScalar(base.qualSatMin, overlay.qualSatMin, 0f, alpha),
            qualSatMax = blendScalar(base.qualSatMax, overlay.qualSatMax, 1f, alpha),
            qualSatFeather = blendScalar(base.qualSatFeather, overlay.qualSatFeather, 0.1f, alpha),
            qualLumMin = blendScalar(base.qualLumMin, overlay.qualLumMin, 0f, alpha),
            qualLumMax = blendScalar(base.qualLumMax, overlay.qualLumMax, 1f, alpha),
            qualLumFeather = blendScalar(base.qualLumFeather, overlay.qualLumFeather, 0.1f, alpha),
            qualInvert = if (alpha >= 0.5f) overlay.qualInvert else base.qualInvert,
            qualShowMatte = if (alpha >= 0.5f) overlay.qualShowMatte else base.qualShowMatte,
            qualHueShift = blendScalar(base.qualHueShift, overlay.qualHueShift, 0f, alpha),
            qualSat = blendScalar(base.qualSat, overlay.qualSat, 1f, alpha),
            qualLum = blendScalar(base.qualLum, overlay.qualLum, 0f, alpha),
            qualContrast = blendScalar(base.qualContrast, overlay.qualContrast, 0f, alpha),
            qualTemp = blendScalar(base.qualTemp, overlay.qualTemp, 0f, alpha),
            qualTint = blendScalar(base.qualTint, overlay.qualTint, 0f, alpha),
            redChannelMultiplier = blendScalar(base.redChannelMultiplier, overlay.redChannelMultiplier, 1f, alpha),
            greenChannelMultiplier = blendScalar(base.greenChannelMultiplier, overlay.greenChannelMultiplier, 1f, alpha),
            blueChannelMultiplier = blendScalar(base.blueChannelMultiplier, overlay.blueChannelMultiplier, 1f, alpha),
            redOffset = blendScalar(base.redOffset, overlay.redOffset, 0f, alpha),
            greenOffset = blendScalar(base.greenOffset, overlay.greenOffset, 0f, alpha),
            blueOffset = blendScalar(base.blueOffset, overlay.blueOffset, 0f, alpha),
            rgbChannelMixer = blendNullableArray(base.rgbChannelMixer, overlay.rgbChannelMixer, identityMixer(), alpha)
        ).let { AdjustmentValidation.clampAll(it) }
    }

    private fun blendScalar(base: Float, overlay: Float, neutral: Float, alpha: Float): Float =
        base + ((overlay - neutral) * alpha)

    private fun blendNullableScalar(base: Float?, overlay: Float?, alpha: Float): Float? {
        if (alpha == 0f) return base
        if (alpha == 1f) return overlay
        if (base == null && overlay == null) return null
        val neutralKelvin = 6500f
        return (base ?: neutralKelvin) + ((overlay ?: neutralKelvin) - neutralKelvin) * alpha
    }

    private fun blendVector(base: Vector3, overlay: Vector3, neutral: Vector3, alpha: Float) = Vector3(
        base.x + (overlay.x - neutral.x) * alpha,
        base.y + (overlay.y - neutral.y) * alpha,
        base.z + (overlay.z - neutral.z) * alpha
    )

    private fun blendArray(base: FloatArray, overlay: FloatArray, neutral: FloatArray, alpha: Float): FloatArray {
        val size = maxOf(base.size, overlay.size, neutral.size)
        return FloatArray(size) { index ->
            val n = neutral.getOrElse(index) { 0f }
            base.getOrElse(index) { n } + (overlay.getOrElse(index) { n } - n) * alpha
        }
    }

    private fun blendNullableArray(base: FloatArray?, overlay: FloatArray?, neutral: FloatArray, alpha: Float): FloatArray? {
        if (base == null && overlay == null) return null
        return blendArray(base ?: neutral, overlay ?: neutral, neutral, alpha)
    }

    private fun identityMixer() = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    private fun blendCurves(base: CurveParams, overlay: CurveParams, opacity: Float): CurveParams {
        val amount = opacity.coerceIn(0f, 1f)
        val defaults = CurveParams()
        return CurveParams(
            masterPoints = blendCurvePoints(base.masterPoints, overlay.masterPoints, defaults.masterPoints, amount),
            redPoints = blendCurvePoints(base.redPoints, overlay.redPoints, defaults.redPoints, amount),
            greenPoints = blendCurvePoints(base.greenPoints, overlay.greenPoints, defaults.greenPoints, amount),
            bluePoints = blendCurvePoints(base.bluePoints, overlay.bluePoints, defaults.bluePoints, amount),
            lumaPoints = blendCurvePoints(base.lumaPoints, overlay.lumaPoints, defaults.lumaPoints, amount),
            hueVsHuePoints = blendCurvePoints(base.hueVsHuePoints, overlay.hueVsHuePoints, defaults.hueVsHuePoints, amount),
            hueVsSatPoints = blendCurvePoints(base.hueVsSatPoints, overlay.hueVsSatPoints, defaults.hueVsSatPoints, amount),
            hueVsLumaPoints = blendCurvePoints(base.hueVsLumaPoints, overlay.hueVsLumaPoints, defaults.hueVsLumaPoints, amount),
            satVsSatPoints = blendCurvePoints(base.satVsSatPoints, overlay.satVsSatPoints, defaults.satVsSatPoints, amount),
            lumaVsSatPoints = blendCurvePoints(base.lumaVsSatPoints, overlay.lumaVsSatPoints, defaults.lumaVsSatPoints, amount)
        )
    }

    private fun blendCurvePoints(
        base: List<CurvePoint>,
        overlay: List<CurvePoint>,
        default: List<CurvePoint>,
        opacity: Float
    ): List<CurvePoint> {
        fun safe(points: List<CurvePoint>): List<CurvePoint> {
            val sorted = points.asSequence()
                .filter { it.x.isFinite() && it.y.isFinite() }
                .map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
                .sortedBy { it.x }
                .take(256)
                .toList()
            if (sorted.isEmpty()) return default
            val unique = ArrayList<CurvePoint>(sorted.size)
            sorted.forEach { point ->
                if (unique.lastOrNull()?.x == point.x) unique[unique.lastIndex] = point
                else unique += point
            }
            return unique
        }

        fun evaluate(points: List<CurvePoint>, x: Float): Float {
            if (points.size == 1) return points.single().y
            var left = points.first()
            if (x <= left.x) return left.y
            for (index in 1 until points.size) {
                val right = points[index]
                if (x <= right.x) {
                    val position = (x - left.x) / (right.x - left.x).coerceAtLeast(0.0001f)
                    return left.y + (right.y - left.y) * position
                }
                left = right
            }
            return points.last().y
        }

        val basePoints = safe(base)
        val overlayPoints = safe(overlay)
        val knots = (listOf(0f, 1f) + basePoints.map { it.x } + overlayPoints.map { it.x })
            .distinct()
            .sorted()
        val sampledKnots = if (knots.size <= 256) knots else List(256) { index ->
            knots[index * (knots.lastIndex) / 255]
        }
        return sampledKnots.map { x ->
            val baseValue = evaluate(basePoints, x)
            val overlayValue = evaluate(overlayPoints, x)
            CurvePoint(x, baseValue + (overlayValue - baseValue) * opacity)
        }
    }

    fun evaluateParamsAtFrame(frame: Long): VideoAdjustmentParams {
        if (keyframes.isEmpty()) return params

        var currentParams = params
        val paramsWithKeyframes = keyframes.groupBy { it.parameterId }

        paramsWithKeyframes.forEach { (paramId, frames) ->
            if (frames.isEmpty()) return@forEach

            val sorted = frames.sortedBy { it.frame }
            val first = sorted.first()
            val last = sorted.last()

            val interpolatedValue = if (frame <= first.frame) {
                first.value
            } else if (frame >= last.frame) {
                last.value
            } else {
                val previous = sorted.last { it.frame <= frame }
                val next = sorted.first { it.frame > frame }

                val progress = (frame - previous.frame).toFloat() / (next.frame - previous.frame).toFloat()

                // Linear interpolation for now
                when (previous.interpolation) {
                    KeyframeInterpolation.HOLD -> previous.value
                    KeyframeInterpolation.LINEAR -> interpolateLinear(previous.value, next.value, progress)
                    KeyframeInterpolation.EASE_IN -> interpolateLinear(previous.value, next.value, progress.pow(2))
                    KeyframeInterpolation.EASE_OUT -> interpolateLinear(previous.value, next.value, 1f - (1f - progress).pow(2))
                    KeyframeInterpolation.EASE_IN_OUT -> {
                        val easeProgress = if (progress < 0.5f) {
                            2f * progress * progress
                        } else {
                            1f - (-2f * progress + 2f).pow(2) / 2f
                        }
                        interpolateLinear(previous.value, next.value, easeProgress)
                    }
                    KeyframeInterpolation.BEZIER -> interpolateLinear(previous.value, next.value, progress) // Fallback to linear
                }
            }

            // Apply interpolated value
            currentParams = applyParamChange(currentParams, paramId, interpolatedValue)
        }

        return AdjustmentValidation.clampAll(currentParams)
    }

    private fun interpolateLinear(start: Float, end: Float, progress: Float): Float {
        return start + (end - start) * progress
    }

    private fun applyParamChange(params: VideoAdjustmentParams, paramId: String, value: Float): VideoAdjustmentParams {
        return when (paramId) {
            "exposureStops" -> params.copy(exposureStops = value)
            "brightness" -> params.copy(brightness = value)
            "contrast" -> params.copy(contrast = value)
            "highlights" -> params.copy(highlights = value)
            "shadows" -> params.copy(shadows = value)
            "whites" -> params.copy(whites = value)
            "blacks" -> params.copy(blacks = value)
            "fade" -> params.copy(fade = value)
            "saturation" -> params.copy(saturation = value)
            "gamma" -> {
                val factor = 2.0.pow(value.coerceIn(-1f, 1f).toDouble()).toFloat()
                params.copy(gamma = Vector3(factor, factor, factor))
            }
            "vibrance" -> params.copy(vibrance = value)
            "temperature" -> params.copy(temperature = value)
            "temperatureKelvin" -> params.copy(temperatureKelvin = value)
            "tint" -> params.copy(tint = value)
            "sharpness" -> params.copy(sharpness = value)
            "clarity" -> params.copy(clarity = value)
            "structure" -> params.copy(structure = value)
            "dehaze" -> params.copy(dehaze = value)
            "grainAmount" -> params.copy(grainAmount = value)
            "grainSize" -> params.copy(grainSize = value)
            "grainRoughness" -> params.copy(grainRoughness = value)
            "vignetteAmount" -> params.copy(vignetteAmount = value)
            "vignetteMidpoint" -> params.copy(vignetteMidpoint = value)
            "vignetteFeather" -> params.copy(vignetteFeather = value)
            "vignetteRoundness" -> params.copy(vignetteRoundness = value)
            "redChannelMultiplier" -> params.copy(redChannelMultiplier = value)
            "greenChannelMultiplier" -> params.copy(greenChannelMultiplier = value)
            "blueChannelMultiplier" -> params.copy(blueChannelMultiplier = value)
            "redOffset" -> params.copy(redOffset = value)
            "greenOffset" -> params.copy(greenOffset = value)
            "blueOffset" -> params.copy(blueOffset = value)
            "shadowBalanceR" -> params.copy(shadowColorBalance = params.shadowColorBalance.copy(x = value))
            "shadowBalanceG" -> params.copy(shadowColorBalance = params.shadowColorBalance.copy(y = value))
            "shadowBalanceB" -> params.copy(shadowColorBalance = params.shadowColorBalance.copy(z = value))
            "midtoneBalanceR" -> params.copy(midtoneColorBalance = params.midtoneColorBalance.copy(x = value))
            "midtoneBalanceG" -> params.copy(midtoneColorBalance = params.midtoneColorBalance.copy(y = value))
            "midtoneBalanceB" -> params.copy(midtoneColorBalance = params.midtoneColorBalance.copy(z = value))
            "highlightBalanceR" -> params.copy(highlightColorBalance = params.highlightColorBalance.copy(x = value))
            "highlightBalanceG" -> params.copy(highlightColorBalance = params.highlightColorBalance.copy(y = value))
            "highlightBalanceB" -> params.copy(highlightColorBalance = params.highlightColorBalance.copy(z = value))
            "liftR" -> params.copy(lift = params.lift.copy(x = value))
            "liftG" -> params.copy(lift = params.lift.copy(y = value))
            "liftB" -> params.copy(lift = params.lift.copy(z = value))
            "gammaR" -> params.copy(gamma = params.gamma.copy(x = value))
            "gammaG" -> params.copy(gamma = params.gamma.copy(y = value))
            "gammaB" -> params.copy(gamma = params.gamma.copy(z = value))
            "gainR" -> params.copy(gain = params.gain.copy(x = value))
            "gainG" -> params.copy(gain = params.gain.copy(y = value))
            "gainB" -> params.copy(gain = params.gain.copy(z = value))
            "offsetR" -> params.copy(offsetWheel = params.offsetWheel.copy(x = value))
            "offsetG" -> params.copy(offsetWheel = params.offsetWheel.copy(y = value))
            "offsetB" -> params.copy(offsetWheel = params.offsetWheel.copy(z = value))
            "skinToneProtection" -> params.copy(skinToneProtection = value)
            "skinToneShowMask" -> params.copy(skinToneShowMask = value > 0.5f)
            "skinToneHueCenter" -> params.copy(skinToneHueCenter = value)
            "skinToneHueWidth" -> params.copy(skinToneHueWidth = value)
            "skinToneReset" -> params.copy(
                skinToneProtection = 0f,
                skinToneShowMask = false,
                skinToneHueCenter = 0.083f,
                skinToneHueWidth = 0.05f
            )
            "lutIntensity" -> params.copy(lutIntensity = value)
            else -> params
        }
    }
}
