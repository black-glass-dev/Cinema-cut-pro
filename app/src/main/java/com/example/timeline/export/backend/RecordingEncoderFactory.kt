package com.example.timeline.export.backend

import android.media.MediaCodecList
import androidx.media3.common.Format
import androidx.media3.transformer.Codec
import androidx.media3.transformer.ExportException
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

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
        safeRecord("codec create requested kind=$kind mime=${format.sampleMimeType} size=${format.width}x${format.height} fps=${format.frameRate} bitrate=${format.bitrate} profile=${format.codecs?.take(80) ?: "unspecified"} thread=$threadName")
        val codec = try {
            createCodec()
        } catch (failure: ExportException) {
            safeRecord("codec create failed kind=$kind mime=${format.sampleMimeType} thread=$threadName type=${failure.javaClass.simpleName}")
            val selectedName = runCatching {
                Regex("name=([^} ,]+)").find(failure.message.orEmpty())?.groupValues?.getOrNull(1)
            }.getOrNull()
            if (selectedName != null) recordAdvertisedCapabilities(selectedName, format)
            throw failure
        } catch (failure: RuntimeException) {
            safeRecord("codec create failed kind=$kind mime=${format.sampleMimeType} thread=$threadName type=${failure.javaClass.simpleName}")
            throw failure
        }

        // Read live codec properties once, before any release can occur. Every diagnostic below
        // is best-effort; failures here must not leak the already-created codec or fail export.
        val codecName = safeCodecName(codec)
        val configuration = safeConfigurationSummary(codec)
        val wrapped = RecordingCodec(codec, kind, codecName, record)
        safeRecord("codec created kind=$kind name=$codecName configuration=$configuration")
        recordAdvertisedCapabilities(codecName, format)
        return wrapped
    }

    private fun safeCodecName(codec: Codec): String = runCatching {
        codec.name.take(100).ifBlank { "unknown" }
    }.getOrDefault("unavailable")

    private fun safeConfigurationSummary(codec: Codec): String = runCatching {
        val format = codec.configurationFormat
        val color = format.colorInfo
        "Media3.configurationFormat=${format.sampleMimeType}:${format.width}x${format.height}@${format.frameRate} " +
            "bitrate=${format.bitrate} codecs=${format.codecs?.take(80) ?: "unknown"} " +
            "colorInfo=${color?.colorSpace ?: "unknown"}/${color?.colorRange ?: "unknown"}/${color?.colorTransfer ?: "unknown"} " +
            "hdrStaticInfo=${color?.hdrStaticInfo != null}; this Format summary is not a readback of the private MediaFormat passed to MediaCodec.configure"
    }.getOrDefault("Media3.configurationFormat unavailable")

    private fun safeRecord(event: String) {
        // Diagnostics must never replace a real codec result or lifecycle exception.
        runCatching { record(event) }
    }

    private fun recordAdvertisedCapabilities(name: String, format: Format) {
        runCatching {
            val info = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.firstOrNull { it.name == name }
                ?: return@runCatching safeRecord("advertised capabilities unavailable for selected codec=$name")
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
            safeRecord("selected codec advertised name=${info.name.take(100)} hardware=${if (android.os.Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else "unknown"} sizeRateSupported=$sizeRate requested=${format.width}x${format.height}@${format.frameRate} bitrateRange=$bitrateRange bitrateModes=$bitrateModes surfaceInput=$surface profiles=$profileLevels")
        }.onFailure { safeRecord("selected codec advertised capabilities query failed type=${it.javaClass.simpleName}") }
    }

    private class RecordingCodec(
        private val delegate: Codec,
        private val kind: String,
        private val cachedName: String,
        private val record: (String) -> Unit
    ) : Codec by delegate {
        private val releaseStarted = AtomicBoolean(false)

        override fun release() {
            if (!releaseStarted.compareAndSet(false, true)) {
                safeRecord(record, "codec repeated release ignored kind=$kind name=$cachedName")
                return
            }
            try {
                // Preserve any real Media3/delegate failure; only the optional log is protected.
                delegate.release()
            } finally {
                safeRecord(record, "codec released kind=$kind name=$cachedName thread=${Thread.currentThread().name.take(72)}")
            }
        }

        private fun safeRecord(record: (String) -> Unit, event: String) {
            runCatching { record(event) }
        }
    }
}
