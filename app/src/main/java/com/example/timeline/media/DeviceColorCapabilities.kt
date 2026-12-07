package com.example.timeline.media

import android.content.Context
import android.opengl.GLES20
import android.os.Build
import android.view.Display

 data class DeviceColorCapabilitySnapshot(
    val glesVersion: String?, val colorBufferFloat: Boolean, val textureFloatLinear: Boolean,
    val displayHdr: Boolean, val hevcMain10: Boolean, val hevcMain10Hdr10: Boolean,
    val abgr2101010: Boolean, val hdrEditing: Boolean
)

fun interface DeviceColorCapabilityProbe { fun probe(context: Context): DeviceColorCapabilitySnapshot }

class DeviceColorCapabilities : DeviceColorCapabilityProbe {
    override fun probe(context: Context): DeviceColorCapabilitySnapshot {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val gl = activityManager?.deviceConfigurationInfo?.glEsVersion
        val extensions = runCatching { GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty() }.getOrDefault("")
        val display = if (Build.VERSION.SDK_INT >= 23) {
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
            manager?.getDisplay(Display.DEFAULT_DISPLAY)
        } else null
        val hdr = if (Build.VERSION.SDK_INT >= 26) display?.isHdr == true else false
        val codecs = if (Build.VERSION.SDK_INT >= 21) android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos else emptyArray()
        val capabilities = codecs.filter { it.isEncoder }.flatMap { info ->
            runCatching { info.getCapabilitiesForType("video/hevc").let { listOf(info.name to it) } }.getOrDefault(emptyList())
        }
        val profile10 = Build.VERSION.SDK_INT >= 24 && capabilities.any { (_, c) -> c.profileLevels.any { it.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 } }
        val hdr10 = Build.VERSION.SDK_INT >= 29 && capabilities.any { (_, c) -> c.profileLevels.any { it.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 } }
        val abgr = Build.VERSION.SDK_INT >= 29 && capabilities.any { (_, c) -> c.colorFormats.contains(android.media.MediaCodecInfo.CodecCapabilities.COLOR_Format32bitABGR2101010) }
        val hdrEdit = Build.VERSION.SDK_INT >= 33 && capabilities.any { (_, c) -> c.isFeatureSupported(android.media.MediaCodecInfo.CodecCapabilities.FEATURE_HdrEditing) }
        return DeviceColorCapabilitySnapshot(gl, extensions.contains("GL_EXT_color_buffer_float"), extensions.contains("GL_OES_texture_float_linear"), hdr, profile10, hdr10, abgr, hdrEdit)
    }
}
