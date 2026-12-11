package com.example.model.adjustments.engine

import com.example.model.adjustments.LogProfile

interface LogCurveTransform {
    val sourceProfile: LogProfile
    
    /**
     * Converts a non-linear LOG signal into linear light.
     * Evaluates the formula for the specific camera log curve.
     */
    fun linearize(signal: Float): Float
    
    /**
     * Optional for reverting.
     */
    fun delinearize(linear: Float): Float
}

class SLog3Transform : LogCurveTransform {
    override val sourceProfile = LogProfile.SLOG3

    /** Sony S-Log3 curve only. Input/output are normalized 10-bit code values (0..1). */
    override fun linearize(signal: Float): Float {
        val cv = signal * CODE_MAX
        return if (cv >= CODE_BREAK) {
            (0.19 * Math.pow(10.0, (cv - 420.0) / 261.5) - 0.01).toFloat()
        } else {
            ((cv - 95.0) * 0.01125 / (CODE_BREAK - 95.0)).toFloat()
        }
    }

    /** Inverse Sony S-Log3 curve; scene-linear reflection in the matching normalized scale. */
    override fun delinearize(linear: Float): Float {
        val cv = if (linear >= LINEAR_BREAK) {
            420.0 + 261.5 * Math.log10((linear + 0.01f).toDouble() / 0.19)
        } else {
            linear * (CODE_BREAK - 95.0) / 0.01125 + 95.0
        }
        return (cv / CODE_MAX).toFloat()
    }

    private companion object {
        const val CODE_MAX = 1023.0
        const val CODE_BREAK = 171.2102946929
        const val LINEAR_BREAK = 0.01125f
    }
}

class GenericLogTransform(override val sourceProfile: LogProfile) : LogCurveTransform {
    override fun linearize(signal: Float): Float = signal // Identity placeholder
    override fun delinearize(linear: Float): Float = linear
}

object LogCurveFactory {
    fun create(profile: LogProfile): LogCurveTransform {
        return when (profile) {
            LogProfile.SLOG3 -> SLog3Transform()
            // Expand with C-Log, V-Log, etc as replaceable modules
            else -> GenericLogTransform(profile)
        }
    }
}
