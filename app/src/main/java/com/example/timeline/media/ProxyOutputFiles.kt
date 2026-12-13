package com.example.timeline.media

import android.system.Os
import java.io.File
import java.util.UUID

/** Publishes completed proxy files without exposing an in-progress/partial MP4 as READY. */
internal object ProxyOutputFiles {
    fun stagingFileFor(outputFile: File, token: String = UUID.randomUUID().toString()): File {
        val parent = requireNotNull(outputFile.parentFile) { "Proxy output must have a parent directory." }
        val extension = outputFile.extension.ifBlank { "mp4" }
        val baseName = outputFile.nameWithoutExtension.ifBlank { "proxy" }
        return File(parent, "$baseName.pending-$token.$extension")
    }

    /** Validate the completed staging file before atomically replacing any existing proxy. */
    fun publishValidated(
        stagingFile: File,
        outputFile: File,
        validateStaging: () -> Unit,
        rename: (String, String) -> Unit = Os::rename
    ) {
        val stagingParent = requireNotNull(stagingFile.parentFile).canonicalFile
        val outputParent = requireNotNull(outputFile.parentFile).canonicalFile
        require(stagingParent == outputParent) { "Proxy staging and destination files must share a directory." }
        require(stagingFile.isFile && stagingFile.length() > 0L) { "Proxy staging output is missing or empty." }
        validateStaging()
        // POSIX rename replaces the prior file atomically when both files are on the same volume.
        // Until this succeeds, a prior published proxy remains untouched.
        rename(stagingFile.absolutePath, outputFile.absolutePath)
        check(outputFile.isFile && outputFile.length() > 0L) { "Validated proxy could not be published." }
    }
}
