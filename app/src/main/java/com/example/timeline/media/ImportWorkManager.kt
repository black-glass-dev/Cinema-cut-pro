package com.example.timeline.media

import android.content.Context
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.util.UUID

class ImportWorkManager(private val context: Context) {
    private val workManager = WorkManager.getInstance(context)

    /** Builds the request separately so its id can be saved with the project before enqueueing. */
    fun createProxyRequest(asset: MediaAsset, maxDimension: Int = 1280): OneTimeWorkRequest {
        val cacheDir = File(context.filesDir, "proxy_cache")
        if (!cacheDir.isDirectory && !cacheDir.mkdirs()) {
            throw IllegalStateException("Proxy output directory could not be created.")
        }
        val outputFile = File(cacheDir, "proxy_${asset.assetId}.mp4")
        val sourceUri = resolveSourceUri(asset)

        val inputData = Data.Builder()
            .putString(ProxyGenerationWorker.KEY_ASSET_ID, asset.assetId)
            .putString(ProxyGenerationWorker.KEY_SOURCE_URI, sourceUri)
            .putString(ProxyGenerationWorker.KEY_OUTPUT_URI, Uri.fromFile(outputFile).toString())
            .putInt(ProxyGenerationWorker.KEY_SOURCE_WIDTH, asset.metadata.width)
            .putInt(ProxyGenerationWorker.KEY_SOURCE_HEIGHT, asset.metadata.height)
            .putInt(ProxyGenerationWorker.KEY_MAX_DIMENSION, maxDimension.coerceIn(240, 3840))
            .putBoolean(ProxyGenerationWorker.KEY_HAS_AUDIO, asset.metadata.hasAudio)
            .putBoolean(ProxyGenerationWorker.KEY_SOURCE_HDR, asset.metadata.videoStreams.any { it.isHdr })
            .putInt(ProxyGenerationWorker.KEY_SOURCE_BIT_DEPTH, asset.metadata.videoStreams.firstNotNullOfOrNull { it.bitDepth } ?: -1)
            .putInt(ProxyGenerationWorker.KEY_SOURCE_COLOR_TRANSFER, asset.metadata.videoStreams.firstNotNullOfOrNull { it.colorTransfer } ?: -1)
            .build()

        return OneTimeWorkRequestBuilder<ProxyGenerationWorker>()
            .setInputData(inputData)
            .addTag(proxyWorkTag(asset.projectId, asset.assetId))
            .build()
    }

    /** Serialize proxy encoders process-wide; this bounds proxy/proxy codec overlap, not export overlap. */
    fun enqueueProxyRequest(request: OneTimeWorkRequest) {
        workManager.enqueueUniqueWork(
            "cinema_cut_proxy_encoder_serial_queue",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    /** Kept as a convenience for callers that do not need to persist the request id first. */
    fun startProxyJob(asset: MediaAsset): UUID {
        val request = createProxyRequest(asset)
        enqueueProxyRequest(request)
        return request.id
    }

    private fun resolveSourceUri(asset: MediaAsset): String =
        ProxySourceUriResolver.resolve(
            asset.localOriginalUriString,
            asset.originalUriString
        ) { path ->
            val file = File(path)
            file.isFile && file.length() > 0L
        }

    companion object {
        fun proxyWorkTag(projectId: String, assetId: String): String =
            "proxy:$projectId:$assetId"
    }
}
