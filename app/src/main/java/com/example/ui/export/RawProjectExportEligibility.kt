package com.example.ui.export

import com.example.timeline.core.TimelineProject
import com.example.timeline.core.TrackType
import com.example.timeline.media.MediaAsset
import com.example.timeline.media.MediaAssetType
import com.example.timeline.media.MotionCamRawFormat

/**
 * Product gate for codecs that are intended only for RAW-source workflows.
 * A source is RAW only after the importer has successfully identified MCRAW v3 from its
 * container/decoder evidence. Names, extensions and generic MOV MIME/container labels are ignored.
 */
internal enum class RawProjectExportEligibility {
    NO_RAW_SOURCES,
    RAW_ONLY,
    MIXED_RAW_AND_NON_RAW,
    INDETERMINATE
}

internal fun classifyRawProjectExportEligibility(project: TimelineProject): RawProjectExportEligibility {
    val visibleClips = project.tracks.asSequence()
        .filter { it.type == TrackType.VIDEO && it.isVisible }
        .flatMap { it.clips.asSequence() }
        .filter { it.isEnabled }
        .toList()
    if (visibleClips.isEmpty()) return RawProjectExportEligibility.INDETERMINATE

    val evidence = visibleClips.map { clip ->
        val asset = project.mediaAssets.firstOrNull { it.assetId == clip.mediaId }
            ?: return@map SourceKind.UNKNOWN
        classifyRawSourceEvidence(asset)
    }
    val hasRaw = evidence.any { it == SourceKind.RAW }
    val hasNonRaw = evidence.any { it == SourceKind.NON_RAW }
    if (hasRaw && hasNonRaw) return RawProjectExportEligibility.MIXED_RAW_AND_NON_RAW
    if (evidence.any { it == SourceKind.UNKNOWN }) return RawProjectExportEligibility.INDETERMINATE
    return if (hasRaw) RawProjectExportEligibility.RAW_ONLY else RawProjectExportEligibility.NO_RAW_SOURCES
}

private enum class SourceKind { RAW, NON_RAW, UNKNOWN }

private fun classifyRawSourceEvidence(asset: MediaAsset): SourceKind {
    val video = asset.metadata.videoStreams
    val isDecodedMcraw = asset.metadata.containerFormat.equals("MotionCam RAW (MCRAW v3)", ignoreCase = true) &&
        asset.metadata.hasVideo && video.size == 1 &&
        video.single().codecName.equals("motioncam-raw", ignoreCase = true) &&
        video.single().codecMime.equals(MotionCamRawFormat.MIME_TYPE, ignoreCase = true)
    if (isDecodedMcraw) return SourceKind.RAW

    // A real, populated video stream or an imported still is evidence of a known non-MCRAW source.
    // In particular, a MOV/MP4 filename or container alone never classifies as RAW.
    if (asset.assetType == MediaAssetType.IMAGE) return SourceKind.NON_RAW
    val hasRecognizedVideoEvidence = asset.metadata.hasVideo && video.isNotEmpty() && video.all {
        it.codecName.isNotBlank() && it.codecMime.isNotBlank()
    }
    return if (hasRecognizedVideoEvidence) SourceKind.NON_RAW else SourceKind.UNKNOWN
}
