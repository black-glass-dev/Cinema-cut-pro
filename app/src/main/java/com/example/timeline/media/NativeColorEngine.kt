package com.example.timeline.media

/** Optional native color metadata bridge. All entry points are guarded for JVM/Robolectric. */
object NativeColorEngine {
    val isAvailable: Boolean = try {
        System.loadLibrary("native_color_engine_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun nativeProbeFile(path: String): String?
    external fun nativeProbeFd(fd: Int): String?
    external fun nativeProbeFdTrack(fd: Int, videoOrdinal: Int): String?
    external fun nativeComputeColorMatrix(srcPrimaries: Int, dstPrimaries: Int): FloatArray?
    external fun nativeParseCubeLut(path: String): ByteArray?
    external fun nativeBakeCubeLut3d(data: ByteArray, size: Int): FloatArray?
    external fun nativeBakeGradeLut3d(size: Int, inputTransfer: Int, srcPrimaries: Int, dstPrimaries: Int, outputTransfer: Int, exposureGain: Float, brightness: Float, contrast: Float, toneMappingMode: Int, highlightRolloff: Float): FloatArray?
    external fun nativeAnalyzeScopes(rgba: FloatArray, width: Int, height: Int): FloatArray?
}
