package com.example.timeline.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProxyOutputFilesTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun stagingOutputKeepsMp4ExtensionAndSharesDestinationDirectory() {
        val output = File(temporaryFolder.root, "proxy_asset.mp4")
        val staging = ProxyOutputFiles.stagingFileFor(output, token = "attempt-1")

        assertEquals("proxy_asset.pending-attempt-1.mp4", staging.name)
        assertEquals(output.parentFile, staging.parentFile)
        assertTrue(staging.name.endsWith(".mp4"))
    }

    @Test
    fun validationFailureKeepsPreviouslyPublishedProxyAndDoesNotRename() {
        val output = File(temporaryFolder.root, "proxy_asset.mp4").apply { writeText("good-old-proxy") }
        val staging = ProxyOutputFiles.stagingFileFor(output, token = "invalid").apply { writeText("bad-new-proxy") }
        var renameCalled = false

        val failure = runCatching {
            ProxyOutputFiles.publishValidated(
                stagingFile = staging,
                outputFile = output,
                validateStaging = { error("invalid test media") },
                rename = { _, _ -> renameCalled = true }
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("good-old-proxy", output.readText())
        assertTrue(staging.isFile)
        assertTrue(!renameCalled)
    }

    @Test
    fun renameFailureKeepsPreviouslyPublishedProxy() {
        val output = File(temporaryFolder.root, "proxy_asset.mp4").apply { writeText("good-old-proxy") }
        val staging = ProxyOutputFiles.stagingFileFor(output, token = "rename-failure").apply { writeText("good-new-proxy") }

        val failure = runCatching {
            ProxyOutputFiles.publishValidated(
                stagingFile = staging,
                outputFile = output,
                validateStaging = { assertEquals("good-new-proxy", staging.readText()) },
                rename = { _, _ -> throw java.io.IOException("simulated rename failure") }
            )
        }.exceptionOrNull()

        assertTrue(failure is java.io.IOException)
        assertEquals("good-old-proxy", output.readText())
        assertTrue(staging.isFile)
    }

    @Test
    fun successfulValidationAtomicallyReplacesOldFileWithValidatedStaging() {
        val output = File(temporaryFolder.root, "proxy_asset.mp4").apply { writeText("good-old-proxy") }
        val staging = ProxyOutputFiles.stagingFileFor(output, token = "valid").apply { writeText("good-new-proxy") }
        var validationSawStagingBeforeRename = false

        ProxyOutputFiles.publishValidated(
            stagingFile = staging,
            outputFile = output,
            validateStaging = {
                validationSawStagingBeforeRename = staging.isFile && output.readText() == "good-old-proxy"
            },
            rename = { from, to ->
                java.nio.file.Files.move(
                    java.nio.file.Paths.get(from),
                    java.nio.file.Paths.get(to),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            }
        )

        assertTrue(validationSawStagingBeforeRename)
        assertEquals("good-new-proxy", output.readText())
        assertTrue(!staging.exists())
    }

    @Test
    fun incompleteStagingCannotReplaceGoodProxy() {
        val output = File(temporaryFolder.root, "proxy_asset.mp4").apply { writeText("good-old-proxy") }
        val staging = ProxyOutputFiles.stagingFileFor(output, token = "empty").apply { createNewFile() }

        val failure = runCatching {
            ProxyOutputFiles.publishValidated(staging, output, validateStaging = {}) { _, _ ->
                error("rename must not be called for empty staging")
            }
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals("good-old-proxy", output.readText())
    }
}
