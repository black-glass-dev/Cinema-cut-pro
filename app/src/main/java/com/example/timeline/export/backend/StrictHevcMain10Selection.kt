package com.example.timeline.export.backend

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.EncoderSelector
import com.google.common.collect.ImmutableList

/** Strict SDR Main10 selection. Advertised levels are filtered by HEVC Annex A limits and Android's size/rate/bitrate capabilities. */
internal data class Main10EncoderChoice(val info: MediaCodecInfo, val profile: Int, val level: Int)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object StrictHevcMain10Selection {
    private data class LevelLimit(val value: Int, val maxLumaSamples: Long, val maxLumaSamplesPerSecond: Long, val mainTierBps: Long, val highTierBps: Long?)
    private val levels by lazy {
        val p = MediaCodecInfo.CodecProfileLevel::class.java
        fun value(name: String) = runCatching { p.getField(name).getInt(null) }.getOrNull()
        listOf(
            LevelLimit(value("HEVCMainTierLevel1") ?: 0, 36864, 552960, 128_000, null),
            LevelLimit(value("HEVCMainTierLevel2") ?: 0, 122880, 3686400, 1_500_000, null),
            LevelLimit(value("HEVCMainTierLevel21") ?: 0, 245760, 7372800, 3_000_000, null),
            LevelLimit(value("HEVCMainTierLevel3") ?: 0, 552960, 16588800, 6_000_000, null),
            LevelLimit(value("HEVCMainTierLevel31") ?: 0, 983040, 33177600, 10_000_000, null),
            LevelLimit(value("HEVCMainTierLevel4") ?: 0, 2228224, 66846720, 12_000_000, null),
            LevelLimit(value("HEVCMainTierLevel41") ?: 0, 2228224, 133693440, 20_000_000, null),
            LevelLimit(value("HEVCMainTierLevel5") ?: 0, 8912896, 267386880, 25_000_000, 100_000_000),
            LevelLimit(value("HEVCMainTierLevel51") ?: 0, 8912896, 534773760, 40_000_000, 160_000_000),
            LevelLimit(value("HEVCMainTierLevel52") ?: 0, 8912896, 1069547520, 60_000_000, 240_000_000),
            LevelLimit(value("HEVCMainTierLevel6") ?: 0, 35651584, 1069547520, 60_000_000, 240_000_000),
            LevelLimit(value("HEVCMainTierLevel61") ?: 0, 35651584, 2139095040, 120_000_000, 480_000_000),
            LevelLimit(value("HEVCMainTierLevel62") ?: 0, 35651584, 4278190080, 240_000_000, 800_000_000)
        ).filter { it.value != 0 }.sortedBy { it.maxLumaSamplesPerSecond }
    }

    fun choose(infos: List<MediaCodecInfo>, width: Int, height: Int, fps: Float, bitrate: Int): Main10EncoderChoice? {
        if (width <= 0 || height <= 0 || !fps.isFinite() || fps <= 0f || bitrate <= 0) return null
        val profile = MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
        val samples = width.toLong() * height
        val rate = (samples * fps).toLong()
        for (info in infos) {
            if (info.isEncoder.not() || !info.supportedTypes.any { it.equals(MimeTypes.VIDEO_H265, true) }) continue
            val caps = runCatching { info.getCapabilitiesForType(MimeTypes.VIDEO_H265) }.getOrNull() ?: continue
            val video = caps.videoCapabilities ?: continue
            if (!runCatching { video.areSizeAndRateSupported(width, height, fps.toDouble()) }.getOrDefault(false)) continue
            if (bitrate !in video.bitrateRange) continue
            val entries = caps.profileLevels.filter { it.profile == profile }
            for (entry in entries) {
                // Android level constants encode both tier and level; only exact advertised values are candidates.
                val lim = levels.firstOrNull { it.value == entry.level } ?: continue
                val highTier = runCatching { MediaCodecInfo.CodecProfileLevel::class.java.fields.firstOrNull { it.name.startsWith("HEVCHighTier") && it.getInt(null) == entry.level } != null }.getOrDefault(false)
                val maxRate = if (highTier) lim.highTierBps ?: continue else lim.mainTierBps
                if (samples <= lim.maxLumaSamples && rate <= lim.maxLumaSamplesPerSecond && bitrate.toLong() <= maxRate) {
                    return Main10EncoderChoice(info, profile, entry.level)
                }
            }
        }
        return null
    }

    fun selector(choice: Main10EncoderChoice): EncoderSelector = EncoderSelector { mime ->
        if (mime == MimeTypes.VIDEO_H265) ImmutableList.of(choice.info) else EncoderSelector.DEFAULT.selectEncoderInfos(mime)
    }

    fun selectDefault(width: Int, height: Int, fps: Float, bitrate: Int): Main10EncoderChoice? =
        choose(EncoderSelector.DEFAULT.selectEncoderInfos(MimeTypes.VIDEO_H265), width, height, fps, bitrate)
}
