package com.example.timeline.export.backend

import android.media.MediaCodecList
import androidx.media3.common.Format
import androidx.media3.transformer.Codec
import androidx.media3.transformer.ExportException
import java.util.ArrayDeque

internal class BoundedCodecEventLog(private val capacity: Int = 40) {
    private val events = ArrayDeque<String>()
    @Synchronized fun add(event: String) {
        if (events.size >= capacity) events.removeFirst()
        events.addLast(event.take(360))
    }
    @Synchronized fun snapshot(): List<String> = events.toList()
    @Synchronized fun render(): String = snapshot().joinToString("\n")
}

/** Records codec create/release boundaries without changing Media3's selection or configuration. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class RecordingEncoderFactory(
    private val delegate: Codec.EncoderFactory,
    private val record: (String) -> Unit
) : Codec.EncoderFactory by delegate {
    override fun createForVideoEncoding(format: Format, logSessionId: android.media.metrics.LogSessionId?): Codec =
        create("video", format) { delegate.createForVideoEncoding(format, logSessionId) }

    override fun createForAudioEncoding(format: Format, logSessionId: android.media.metrics.LogSessionId?): Codec =
        create("audio", format) { delegate.createForAudioEncoding(format, logSessionId) }

    private inline fun create(kind: String, format: Format, createCodec: () -> Codec): Codec {
        val threadName = Thread.currentThread().name.take(72)
        record("codec create requested kind=$kind mime=${format.sampleMimeType} size=${format.width}x${format.height} fps=${format.frameRate} bitrate=${format.bitrate} profile=${format.codecs?.take(80) ?: "unspecified"} thread=$threadName")
        val codec = try {
            createCodec()
        } catch (failure: ExportException) {
            record("codec create failed kind=$kind mime=${format.sampleMimeType} thread=$threadName type=${failure.javaClass.simpleName}")
            val selectedName = Regex("name=([^} ,]+)").find(failure.message.orEmpty())?.groupValues?.getOrNull(1)
            if (selectedName != null) recordAdvertisedCapabilities(selectedName, format, record)
            throw failure
        } catch (failure: RuntimeException) {
            record("codec create failed kind=$kind mime=${format.sampleMimeType} thread=$threadName type=${failure.javaClass.simpleName}")
            throw failure
        }
        record("codec created kind=$kind name=${codec.name.take(100)} configuration=${codec.configurationFormat.sampleMimeType}:${codec.configurationFormat.width}x${codec.configurationFormat.height}@${codec.configurationFormat.frameRate} bitrate=${codec.configurationFormat.bitrate}")
        recordAdvertisedCapabilities(codec.name, format, record)
        return RecordingCodec(codec, kind, record)
    }

    private fun recordAdvertisedCapabilities(name: String, format: Format, record: (String) -> Unit) {
        runCatching {
            val info = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.firstOrNull { it.name == name }
                ?: return@runCatching record("advertised capabilities unavailable for selected codec=$name")
            val type = format.sampleMimeType ?: return@runCatching
            val caps = info.getCapabilitiesForType(type)
            val video = caps.videoCapabilities
            val encoder = caps.encoderCapabilities
            val requestedFrameRate = format.frameRate.takeIf { it > 0f }?.toDouble() ?: 30.0
            val sizeRate = video?.let { runCatching { it.areSizeAndRateSupported(format.width, format.height, requestedFrameRate) }.getOrDefault(false) }
            val bitrateRange = video?.bitrateRange?.toString() ?: "unavailable"
            val surface = caps.colorFormats.contains(android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            val profileLevels = caps.profileLevels.joinToString(",") { "${it.profile}/${it.level}" }.take(240)
            val bitrateModes = (0..2).filter { encoder?.isBitrateModeSupported(it) == true }.joinToString(",")
            record("selected codec advertised name=${info.name.take(100)} hardware=${if (android.os.Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else "unknown"} sizeRateSupported=$sizeRate requested=${format.width}x${format.height}@${format.frameRate} bitrateRange=$bitrateRange bitrateModes=$bitrateModes surfaceInput=$surface profiles=$profileLevels")
        }.onFailure { record("selected codec advertised capabilities query failed type=${it.javaClass.simpleName}") }
    }

    private class RecordingCodec(
        private val delegate: Codec,
        private val kind: String,
        private val record: (String) -> Unit
    ) : Codec by delegate {
        override fun release() {
            try {
                delegate.release()
            } finally {
                record("codec released kind=$kind name=${delegate.name.take(100)} thread=${Thread.currentThread().name.take(72)}")
            }
        }
    }
}
