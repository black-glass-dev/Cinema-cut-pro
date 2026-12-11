package com.example.timeline.media

import android.media.MediaFormat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.contentOrNull

/** Per-video-track values returned by FFmpeg's AVStream codec parameters. Null means no evidence. */
data class NativeStreamColorEvidence(
    val streamIndex: Int,
    val videoOrdinal: Int,
    val primariesCicp: Int?,
    val transferCicp: Int?,
    val matrixCicp: Int?,
    val range: Int?,
    val provenance: String,
    val conflictsWithAndroid: Boolean,
    val exactRec709: Boolean
) {
    companion object {
        /** Requires the expected video ordinal; never attaches v:0 data to another MediaExtractor track. */
        fun parse(
            json: String?,
            expectedVideoOrdinal: Int,
            androidStandard: Int?,
            androidTransfer: Int?,
            androidRange: Int?
        ): NativeStreamColorEvidence? {
            if (json == null || expectedVideoOrdinal < 0) return null
            val value = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
            fun integer(name: String, default: Int = 0) = value[name]?.jsonPrimitive?.intOrNull ?: default
            if (integer("videoOrdinal", -1) != expectedVideoOrdinal) return null
            val primaries = integer("primaries").takeIf { it > 0 }
            val transfer = integer("transfer").takeIf { it > 0 }
            val matrix = integer("matrix").takeIf { it > 0 }
            val range = integer("range").takeIf { it > 0 }
            val contradiction = (androidStandard != null && primaries != null &&
                ((androidStandard == MediaFormat.COLOR_STANDARD_BT709 && primaries != 1) ||
                    (androidStandard == MediaFormat.COLOR_STANDARD_BT2020 && primaries != 9))) ||
                ((androidTransfer == MediaFormat.COLOR_TRANSFER_HLG || androidTransfer == MediaFormat.COLOR_TRANSFER_ST2084) &&
                    transfer != null && transfer !in setOf(16, 18)) ||
                (androidRange != null && range != null &&
                    ((androidRange == MediaFormat.COLOR_RANGE_FULL && range != 2) ||
                        (androidRange == MediaFormat.COLOR_RANGE_LIMITED && range != 1)))
            val source = value["evidenceSource"]?.jsonPrimitive?.contentOrNull ?: "FFmpeg AVStream codec parameters"
            val streamIndex = integer("streamIndex", -1)
            return NativeStreamColorEvidence(
                streamIndex = streamIndex,
                videoOrdinal = expectedVideoOrdinal,
                primariesCicp = primaries,
                transferCicp = transfer,
                matrixCicp = matrix,
                range = range,
                provenance = "$source videoOrdinal=$expectedVideoOrdinal avStream=$streamIndex",
                conflictsWithAndroid = contradiction,
                exactRec709 = primaries == 1 && transfer == 1 && matrix == 1 && range in setOf(1, 2) && !contradiction
            )
        }
    }
}
