package com.example.timeline.export.backend

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VerifiedExportOutputPolicyTest {
    private data class Fixture(val root: File, val policy: VerifiedExportOutputPolicy, val staging: File, val userFile: File)

    private fun fixture(): Fixture {
        val root = Files.createTempDirectory("export-staging-policy").toFile()
        val policy = VerifiedExportOutputPolicy(root)
        val staging = File(root, "job-unique.mp4")
        val userFile = File(root.parentFile, "selected-user-video.mp4").apply { writeText("user-data") }
        File(root, "project.json").writeText("project-data")
        return Fixture(root, policy, staging, userFile)
    }

    @Test fun mismatchUnknownAndUnreadableOutputAreNeverSuccessfulAndCleanOwnedStage() {
        listOf("confirmed mismatch", "unknown evidence", "unreadable sample").forEach { reason ->
            val f = fixture()
            f.staging.writeBytes(byteArrayOf(1, 2, 3))
            var backendReportedSuccess = false
            try {
                f.policy.verifyBeforeSuccess(f.staging) { throw IOException(reason) }
                backendReportedSuccess = true
            } catch (expected: IOException) {
                assertEquals(reason, expected.message)
            }
            assertFalse("verification failure cannot report completed", backendReportedSuccess)
            assertFalse("only incomplete app-owned staging is removed", f.staging.exists())
            assertEquals("user-data", f.userFile.readText())
            assertEquals("project-data", File(f.root, "project.json").readText())
        }
    }

    @Test fun cleanupRemovesOnlyFilesInsideTheAppOwnedStagingDirectory() {
        val f = fixture()
        f.staging.writeBytes(byteArrayOf(0, 1))
        assertTrue(f.policy.cleanupStaging(f.staging))
        assertFalse(f.staging.exists())

        assertFalse(f.policy.cleanupStaging(f.userFile))
        assertEquals("user-data", f.userFile.readText())
        assertEquals("project-data", File(f.root, "project.json").readText())
    }

    @Test fun existingOutputPathIsRejectedWithoutDeletingIt() {
        val f = fixture()
        f.staging.writeText("preexisting")
        assertFalse(f.policy.destinationIsAvailable(f.staging))
        assertFalse(f.policy.cleanupStaging(f.staging))
        assertEquals("preexisting", f.staging.readText())
        assertEquals("user-data", f.userFile.readText())
    }

    @Test fun cancellationUsesFailureCleanupAndNeverReportsSuccess() {
        val f = fixture()
        f.staging.writeText("partial output")
        var backendReportedSuccess = false
        try {
            f.policy.verifyBeforeSuccess(f.staging) { throw CancellationException("cancelled") }
            backendReportedSuccess = true
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
        assertFalse(backendReportedSuccess)
        assertFalse(f.staging.exists())
        assertEquals("user-data", f.userFile.readText())
    }

    @Test fun successfulVerificationKeepsTheCompleteStageForTheSeparatePublisherPath() {
        val f = fixture()
        f.staging.writeText("verified-content")
        var verified = false
        f.policy.verifyBeforeSuccess(f.staging) { file ->
            assertEquals("verified-content", file.readText())
            verified = true
        }
        assertTrue(verified)
        assertEquals("verified-content", f.staging.readText())
        assertEquals("user-data", f.userFile.readText())
        assertEquals("project-data", File(f.root, "project.json").readText())
    }
}
