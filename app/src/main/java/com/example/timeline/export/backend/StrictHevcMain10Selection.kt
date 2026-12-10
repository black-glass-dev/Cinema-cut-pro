package com.example.timeline.export.backend

import android.media.MediaCodecInfo
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.EncoderSelector
import com.google.common.collect.ImmutableList

/** Selected encoder and an exact profile/tier/level pair from that encoder's advertised capabilities. */
internal data class Main10EncoderChoice(val info: MediaCodecInfo, val profile: Int, val level: Int)
internal data class Main10ProfileLevel(val profile: Int, val level: Int)
internal enum class HevcTier { MAIN, HIGH }
internal data class HevcLevelChoice(val level: Int, val tier: HevcTier)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object StrictHevcMain10Selection {
    private data class LevelLimit(
        val levelNumber: String,
        val mainConstantName: String,
        val highConstantName: String?,
        val maxLumaSamples: Long,
        val maxLumaSamplesPerSecond: Long,
        val mainTierBps: Long,
        val highTierBps: Long?
    )

    // HEVC Annex A level limits (MaxLumaPs, MaxLumaSr, MaxBR); High Tier is normative only
    // from level 4. Android exposes tier-specific constants for these entries. The level values
    // are looked up by symbolic Android constant names rather than inferred from their integers.
    private val limits = listOf(
        LevelLimit("1", "HEVCMainTierLevel1", null, 36_864, 552_960, 128_000, null),
        LevelLimit("2", "HEVCMainTierLevel2", null, 122_880, 3_686_400, 1_500_000, null),
        LevelLimit("2.1", "HEVCMainTierLevel21", null, 245_760, 7_372_800, 3_000_000, null),
        LevelLimit("3", "HEVCMainTierLevel3", null, 552_960, 16_588_800, 6_000_000, null),
        LevelLimit("3.1", "HEVCMainTierLevel31", null, 983_040, 33_177_600, 10_000_000, null),
        LevelLimit("4", "HEVCMainTierLevel4", "HEVCHighTierLevel4", 2_228_224, 66_846_720, 12_000_000, 30_000_000),
        LevelLimit("4.1", "HEVCMainTierLevel41", "HEVCHighTierLevel41", 2_228_224, 133_693_440, 20_000_000, 50_000_000),
        LevelLimit("5", "HEVCMainTierLevel5", "HEVCHighTierLevel5", 8_912_896, 267_386_880, 25_000_000, 100_000_000),
        LevelLimit("5.1", "HEVCMainTierLevel51", "HEVCHighTierLevel51", 8_912_896, 534_773_760, 40_000_000, 160_000_000),
        LevelLimit("5.2", "HEVCMainTierLevel52", "HEVCHighTierLevel52", 8_912_896, 1_069_547_520, 60_000_000, 240_000_000),
        LevelLimit("6", "HEVCMainTierLevel6", "HEVCHighTierLevel6", 35_651_584, 1_069_547_520, 60_000_000, 240_000_000),
        LevelLimit("6.1", "HEVCMainTierLevel61", "HEVCHighTierLevel61", 35_651_584, 2_139_095_040, 120_000_000, 480_000_000),
        LevelLimit("6.2", "HEVCMainTierLevel62", "HEVCHighTierLevel62", 35_651_584, 4_278_190_080, 240_000_000, 800_000_000)
    )

    private fun platformLevelConstant(name: String): Int? = runCatching {
        MediaCodecInfo.CodecProfileLevel::class.java.getField(name).getInt(null)
    }.getOrNull()

    /** Resolves an Android advertised level to level+tier. Unknown values never get guessed. */
    fun resolveLevel(level: Int): HevcLevelChoice? {
        for (entry in limits) {
            if (platformLevelConstant(entry.mainConstantName) == level) return HevcLevelChoice(level, HevcTier.MAIN)
            val highName = entry.highConstantName ?: continue
            if (platformLevelConstant(highName) == level) return HevcLevelChoice(level, HevcTier.HIGH)
        }
        return null
    }

    /** Pure decision function so level/tier and unsupported-capability cases are directly testable. */
    fun chooseAdvertisedLevel(
        advertised: List<Main10ProfileLevel>,
        width: Int,
        height: Int,
        fps: Float,
        bitrate: Int,
        sizeRateSupported: Boolean,
        bitrateSupported: Boolean,
        reject: (String) -> Unit = {}
    ): HevcLevelChoice? {
        if (width <= 0 || height <= 0 || !fps.isFinite() || fps <= 0f || bitrate <= 0) {
            reject("invalid requested size/rate/bitrate")
            return null
        }
        if (!sizeRateSupported) { reject("Android video size/rate capability does not support request"); return null }
        if (!bitrateSupported) { reject("requested bitrate outside encoder bitrate range"); return null }
        val main10 = MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
        val samples = width.toLong() * height
        val sampleRate = kotlin.math.ceil(samples * fps.toDouble()).toLong()
        for (entry in advertised) {
            val tierLevel = resolveLevel(entry.level)
            if (tierLevel == null) { reject("unknown advertised profile=${entry.profile} level=${entry.level}"); continue }
            if (entry.profile != main10) { reject("wrong advertised HEVC profile=${entry.profile} level=${entry.level}"); continue }
            val limit = limits.firstOrNull { row ->
                platformLevelConstant(if (tierLevel.tier == HevcTier.MAIN) row.mainConstantName else row.highConstantName ?: "") == entry.level
            }
            if (limit == null) {
                reject("unmapped HEVC ${tierLevel.tier} tier level=${entry.level}")
                continue
            }
            if (samples > limit.maxLumaSamples || sampleRate > limit.maxLumaSamplesPerSecond) {
                reject("HEVC ${tierLevel.tier} tier level ${limit.levelNumber} luma limits exceeded")
                continue
            }
            val tierBitrate = if (tierLevel.tier == HevcTier.MAIN) limit.mainTierBps else limit.highTierBps
            if (tierBitrate == null || bitrate.toLong() > tierBitrate) {
                reject("HEVC ${tierLevel.tier} tier level ${limit.levelNumber} bitrate limit exceeded (max=${tierBitrate ?: "undefined"})")
                continue
            }
            return tierLevel
        }
        if (advertised.isEmpty()) reject("encoder advertises no HEVC Main10 profile-level entries")
        return null
    }

    fun choose(infos: List<MediaCodecInfo>, width: Int, height: Int, fps: Float, bitrate: Int, reject: (String) -> Unit = {}): Main10EncoderChoice? {
        val main10 = MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
        for (info in infos) {
            val name = info.name.take(100)
            if (!info.isEncoder || !info.supportedTypes.any { it.equals(MimeTypes.VIDEO_H265, true) }) {
                reject("codec=$name rejected: not a HEVC encoder")
                continue
            }
            val caps = runCatching { info.getCapabilitiesForType(MimeTypes.VIDEO_H265) }.getOrNull()
            if (caps == null) { reject("codec=$name rejected: HEVC capabilities unavailable"); continue }
            val video = caps.videoCapabilities
            if (video == null) { reject("codec=$name rejected: video capabilities unavailable"); continue }
            val sizeRate = runCatching { video.areSizeAndRateSupported(width, height, fps.toDouble()) }.getOrDefault(false)
            val bitrateSupported = bitrate in video.bitrateRange
            val advertised = caps.profileLevels.map { Main10ProfileLevel(it.profile, it.level) }
            val profileSummary = advertised.joinToString(",") { "${it.profile}/${it.level}" }.take(200)
            val selectedLevel = chooseAdvertisedLevel(advertised, width, height, fps, bitrate, sizeRate, bitrateSupported) { reason ->
                reject("codec=$name candidate profiles=$profileSummary request=${width}x${height}@${fps}fps bitrate=$bitrate rejected: $reason")
            }
            if (selectedLevel != null) {
                reject("codec=$name accepted candidate tier=${selectedLevel.tier} level=${selectedLevel.level} profiles=$profileSummary request=${width}x${height}@${fps}fps bitrate=$bitrate")
                return Main10EncoderChoice(info, main10, selectedLevel.level)
            }
        }
        return null
    }

    fun selectDefault(width: Int, height: Int, fps: Float, bitrate: Int, reject: (String) -> Unit = {}): Main10EncoderChoice? =
        choose(EncoderSelector.DEFAULT.selectEncoderInfos(MimeTypes.VIDEO_H265), width, height, fps, bitrate, reject)

    fun selector(choice: Main10EncoderChoice): EncoderSelector = EncoderSelector { mime ->
        if (mime == MimeTypes.VIDEO_H265) ImmutableList.of(choice.info) else EncoderSelector.DEFAULT.selectEncoderInfos(mime)
    }
}
