package com.example.timeline.media

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import com.example.timeline.export.backend.BoundedCodecEventLog
import com.example.timeline.export.backend.RecordingEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Media3TranscoderBackend(private val context: Context) : TranscoderBackend {
    override val isAvailable: Boolean = true
    override val name: String = "Media3 Transformer"
    
    @Volatile private var transformer: Transformer? = null
    @Volatile private var transformerLooper: Media3TransformerLooper? = null

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun transcode(
        sourceUri: Uri,
        outputUri: Uri,
        settings: ProxySettings
    ): Flow<TranscodeProgress> = callbackFlow {
        trySend(TranscodeProgress.Setup)
        val outputFile = File(outputUri.path ?: error("Proxy output must be a file URI."))
        check(outputFile.parentFile?.isDirectory == true) { "Proxy output directory is unavailable." }
        val stagingFile = ProxyOutputFiles.stagingFileFor(outputFile)
        check(!stagingFile.exists() || stagingFile.delete()) { "Previous proxy staging file could not be replaced." }
        val completedSuccessfully = AtomicBoolean(false)
        val terminalCallbackReceived = AtomicBoolean(false)
        val isRunning = AtomicBoolean(true)
        var progressJob: Job? = null

        val codecEventLog = BoundedCodecEventLog()
        codecEventLog.add("proxy encoder requested mime=${settings.videoMimeType} maxDimension=${settings.maxDimension} sourceSize=${settings.sourceWidth}x${settings.sourceHeight}; actual selected profile is not known until codec creation/output verification")
        val mediaItem = MediaItem.fromUri(sourceUri)
        
        val maxSide = settings.maxDimension.coerceIn(240, 3840)
        val width = settings.sourceWidth
        val height = settings.sourceHeight
        val scaleEffects = mutableListOf<androidx.media3.common.Effect>()
        if (width > 0 && height > 0 && (width > maxSide || height > maxSide)) {
            if (width >= height) {
                var newHeight = (height.toFloat() / width.toFloat() * maxSide).toInt()
                if (newHeight % 2 != 0) newHeight -= 1
                scaleEffects.add(androidx.media3.effect.Presentation.createForWidthAndHeight(maxSide, newHeight, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT))
            } else {
                var newWidth = (width.toFloat() / height.toFloat() * maxSide).toInt()
                if (newWidth % 2 != 0) newWidth -= 1
                scaleEffects.add(androidx.media3.effect.Presentation.createForWidthAndHeight(newWidth, maxSide, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT))
            }
        }
        
        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(androidx.media3.transformer.Effects(emptyList(), scaleEffects))
            .build()
        val sequence = if (settings.audioMimeType == null) {
            EditedMediaItemSequence.withVideoFrom(listOf(editedMediaItem))
        } else {
            EditedMediaItemSequence.withAudioAndVideoFrom(listOf(editedMediaItem))
        }
        val composition = Composition.Builder(sequence)
            .setHdrMode(
                if (settings.shouldToneMapHdrToSdr) {
                    Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
                } else {
                    Composition.HDR_MODE_KEEP_HDR
                }
            )
            .build()
        
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                terminalCallbackReceived.set(true)
                codecEventLog.add("proxy Transformer completed; codec release callbacks should have run before this callback")
                try {
                    if (!stagingFile.isFile || stagingFile.length() <= 0L) {
                        error("Media3 Transformer reported completion without a non-empty proxy file.")
                    }
                    ProxyOutputFiles.publish(stagingFile, outputFile)
                    if (!outputFile.isFile || outputFile.length() <= 0L) {
                        error("The completed proxy could not be published to its destination.")
                    }
                    completedSuccessfully.set(true)
                    trySend(TranscodeProgress.Completed)
                    close()
                } catch (failure: Exception) {
                    trySend(TranscodeProgress.Error(failure))
                    close(failure)
                }
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                terminalCallbackReceived.set(true)
                val reportError = IllegalStateException(
                    "Bounded codec lifecycle events:\n${codecEventLog.render()}",
                    exportException
                )
                trySend(TranscodeProgress.Error(reportError))
                close(exportException)
            }
        }

        val ownedLooper = Media3TransformerLooper("ProxyTransformer-${java.util.UUID.randomUUID()}")
        transformerLooper = ownedLooper
        val activeTransformer = try {
            ownedLooper.run {
                val encoderBuilder = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(settings.videoBitrate).build()
                    )
                    // Allow Media3's documented output-format fallback (which may change dimensions/bitrate). This
                    // is not a retry guarantee for native_setup/NO_MEMORY; keep that failure visible.
                    .setEnableFallback(true)
                if (settings.audioMimeType != null) {
                    encoderBuilder.setRequestedAudioEncoderSettings(
                        androidx.media3.transformer.AudioEncoderSettings.Builder()
                            .setBitrate(settings.audioBitrate).build()
                    )
                }
                val builder = Transformer.Builder(context)
                    .setLooper(ownedLooper.looper)
                    .setEncoderFactory(RecordingEncoderFactory(encoderBuilder.build(), codecEventLog::add))
                    .setVideoMimeType(settings.videoMimeType)
                if (settings.audioMimeType != null) builder.setAudioMimeType(settings.audioMimeType)
                builder.addListener(listener).build().also { builtTransformer ->
                    transformer = builtTransformer
                    builtTransformer.start(composition, stagingFile.absolutePath)
                }
            }
        } catch (error: Exception) {
            val failedTransformer = transformer
            transformer = null
            if (failedTransformer != null) withContext(Dispatchers.IO) {
                runCatching { ownedLooper.runBlocking { failedTransformer.cancel() } }
            }
            transformerLooper = null
            ownedLooper.close()
            stagingFile.delete()
            throw error
        }

        val progressHolder = androidx.media3.transformer.ProgressHolder()

        progressJob = launch(Dispatchers.IO) {
            while (isRunning.get()) {
                val progressState = ownedLooper.run { activeTransformer.getProgress(progressHolder) }
                if (progressState == Transformer.PROGRESS_STATE_AVAILABLE) {
                    trySend(TranscodeProgress.Progress(progressHolder.progress / 100f))
                }
                // Completion and errors are reported by the Transformer listener; other progress
                // states are transient or permanently unavailable and need no separate action.
                delay(500)
            }
        }

        awaitClose {
            isRunning.set(false)
            progressJob?.cancel()
            val active = transformer
            transformer = null
            try {
                if (active != null && !terminalCallbackReceived.get() && !completedSuccessfully.get()) {
                    ownedLooper.runBlocking { active.cancel() }
                }
                if (!completedSuccessfully.get()) stagingFile.delete()
            } finally {
                if (transformerLooper === ownedLooper) transformerLooper = null
                ownedLooper.close()
            }
        }
    }

    override suspend fun cancel() {
        val active = transformer
        val ownedLooper = transformerLooper
        if (active == null || ownedLooper == null) return
        ownedLooper.run { active.cancel() }
    }
}
