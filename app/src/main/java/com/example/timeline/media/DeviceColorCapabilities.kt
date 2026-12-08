package com.example.timeline.media

import android.content.Context
import android.opengl.GLES20
import android.os.Build
import android.view.Display
import com.example.model.adjustments.engine.AdjustmentShaderProgram

 data class DeviceColorCapabilitySnapshot(
    val glesVersion: String?, val colorBufferFloat: Boolean, val textureFloatLinear: Boolean,
    val displayHdr: Boolean, val hevcMain10: Boolean, val hevcMain10Hdr10: Boolean,
    val abgr2101010: Boolean, val hdrEditing: Boolean,
    val yuvP010: Boolean = false,
    val surfaceInput: Boolean = false,
    val hardwareHevcEncoderName: String? = null
)

fun interface DeviceColorCapabilityProbe { fun probe(context: Context): DeviceColorCapabilitySnapshot }

internal fun readGlesExtensionsIfCurrentContext(
    contextCurrent: Boolean,
    readExtensions: () -> String?
): String? = if (contextCurrent) runCatching(readExtensions).getOrNull() else null

class DeviceColorCapabilities(
    private val diagnosticsStage: (String) -> Unit = {}
) : DeviceColorCapabilityProbe {
    override fun probe(context: Context): DeviceColorCapabilitySnapshot {
        diagnosticsStage("capabilities: read Android GL version metadata")
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val gl = activityManager?.deviceConfigurationInfo?.glEsVersion
        diagnosticsStage("capabilities: check current EGL context before GLES query")
        val hasCurrentGlContext = android.opengl.EGL14.eglGetCurrentContext() != android.opengl.EGL14.EGL_NO_CONTEXT
        val extensions = readGlesExtensionsIfCurrentContext(hasCurrentGlContext) {
            GLES20.glGetString(GLES20.GL_EXTENSIONS)
        }
        val colorBufferFloat = extensions?.contains("GL_EXT_color_buffer_float")
            ?: (AdjustmentShaderProgram.latestPrecisionTier.value == AdjustmentShaderProgram.PrecisionTier.FP32)
        val textureFloatLinear = extensions?.contains("GL_OES_texture_float_linear") ?: false
        diagnosticsStage("capabilities: query display HDR metadata")
        val display = if (Build.VERSION.SDK_INT >= 23) {
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
            manager?.getDisplay(Display.DEFAULT_DISPLAY)
        } else null
        val hdr = if (Build.VERSION.SDK_INT >= 26) display?.isHdr == true else false
        diagnosticsStage("capabilities: construct MediaCodecList")
        val codecList = if (Build.VERSION.SDK_INT >= 21) android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS) else null
        diagnosticsStage("capabilities: read codec inventory")
        val codecs = codecList?.codecInfos ?: emptyArray()
        diagnosticsStage("capabilities: scan HEVC encoder types and profiles (${codecs.size} codecs)")
        val allHevcEncoders = codecs.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(android.media.MediaFormat.MIMETYPE_VIDEO_HEVC, true) }
        }.mapNotNull { info ->
            runCatching { info to info.getCapabilitiesForType(android.media.MediaFormat.MIMETYPE_VIDEO_HEVC) }.getOrNull()
        }
        fun isHardware(info: android.media.MediaCodecInfo): Boolean = if (Build.VERSION.SDK_INT >= 29) {
            !info.isSoftwareOnly
        } else {
            !info.name.startsWith("c2.android.", ignoreCase = true) &&
                !info.name.startsWith("OMX.google.", ignoreCase = true)
        }
        val hardware = allHevcEncoders.filter { (info, _) -> isHardware(info) }
        // Prefer the actual hardware encoder(s), but expose capabilities from any HEVC encoder
        // when the device has no hardware option rather than claiming none were probed.
        val candidates = hardware.ifEmpty { allHevcEncoders }
        val profile10 = Build.VERSION.SDK_INT >= 24 && candidates.any { (_, c) ->
            c.profileLevels.any { it.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 }
        }
        val hdr10 = Build.VERSION.SDK_INT >= 29 && candidates.any { (_, c) ->
            c.profileLevels.any { it.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 }
        }
        val abgr = Build.VERSION.SDK_INT >= 33 && candidates.any { (_, c) ->
            c.colorFormats.contains(android.media.MediaCodecInfo.CodecCapabilities.COLOR_Format32bitABGR2101010)
        }
        val p010 = Build.VERSION.SDK_INT >= 33 && candidates.any { (_, c) ->
            c.colorFormats.contains(android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010)
        }
        val surface = candidates.any { (_, c) ->
            c.colorFormats.contains(android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        }
        val hdrEdit = Build.VERSION.SDK_INT >= 33 && candidates.any { (_, c) ->
            c.isFeatureSupported(android.media.MediaCodecInfo.CodecCapabilities.FEATURE_HdrEditing)
        }
        return DeviceColorCapabilitySnapshot(
            gl, colorBufferFloat, textureFloatLinear, hdr, profile10, hdr10, abgr, hdrEdit,
            yuvP010 = p010,
            surfaceInput = surface,
            hardwareHevcEncoderName = hardware.firstOrNull()?.first?.name
        )
    }
}
