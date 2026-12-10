package com.example.timeline.export.backend

import java.io.File

/** Enforces the app-owned export staging boundary before any failure cleanup can delete a file. */
internal class VerifiedExportOutputPolicy(private val stagingDirectory: File) {
    fun isOwnedStagingFile(file: File): Boolean = runCatching {
        file.canonicalFile.parentFile == stagingDirectory.canonicalFile &&
            file.name.endsWith(".mp4") &&
            !file.isDirectory
    }.getOrDefault(false)

    fun destinationIsAvailable(file: File): Boolean = isOwnedStagingFile(file) && !file.exists()

    /** Verification gates successful backend completion; user-visible publication happens later. */
    fun verifyBeforeSuccess(staging: File, verify: (File) -> Unit) {
        require(isOwnedStagingFile(staging)) { "Refusing to verify or clean a file outside app-owned export staging." }
        try {
            check(staging.isFile && staging.length() > 0L) { "App-owned export staging output is missing or empty." }
            verify(staging)
        } catch (failure: Throwable) {
            cleanupStaging(staging)
            throw failure
        }
    }

    fun cleanupStaging(staging: File?): Boolean {
        if (staging == null || !isOwnedStagingFile(staging)) return false
        return runCatching {
            if (!staging.exists()) true else staging.isFile && staging.delete()
        }.getOrDefault(false)
    }
}
