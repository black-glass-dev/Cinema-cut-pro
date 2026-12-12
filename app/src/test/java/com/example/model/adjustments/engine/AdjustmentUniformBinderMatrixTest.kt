package com.example.model.adjustments.engine

import com.example.model.adjustments.ColorSpaceProfile
import com.example.model.adjustments.LogProfile
import com.example.model.adjustments.VideoAdjustmentParams
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AdjustmentUniformBinderMatrixTest {
    @Test fun requiredColorTransformUniformCannotBeSilentlyMissing() {
        val error = assertThrows(IllegalStateException::class.java) {
            AdjustmentUniformBinder.requireColorTransformUniform("uInputLogType", -1)
        }
        assertEquals("Required color-transform shader uniform 'uInputLogType' is missing.", error.message)
        AdjustmentUniformBinder.requireColorTransformUniform("uInputLogType", 0)
    }

    @Test fun missingRequestedMatrixFailsInsteadOfSilentlyUsingIdentity() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            AdjustmentUniformBinder.requireColorMatrix(11, 17) { source, destination ->
                assertEquals(11, source)
                assertEquals(17, destination)
                null
            }
        }
        assertEquals(
            "Color conversion matrix is unavailable for source primaries 11 to destination primaries 17.",
            error.message
        )
    }

    @Test fun malformedRequestedMatrixFailsClearly() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            AdjustmentUniformBinder.requireColorMatrix(11, 17) { _, _ -> floatArrayOf(1f, 0f) }
        }
        assertEquals(
            "Color conversion matrix for source primaries 11 to destination primaries 17 has 2 values; expected 9.",
            error.message
        )
    }

    @Test fun identityIsUsedOnlyWhenSourceAndDestinationSpacesAreTheSame() {
        var computeCalled = false
        val identity = AdjustmentUniformBinder.requireColorMatrix(17, 17) { _, _ ->
            computeCalled = true
            null
        }
        assertArrayEquals(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), identity, 0f)
        assertEquals(false, computeCalled)
    }

    @Test fun computedMatrixIsReturnedWithoutChangingItsDirection() {
        val reference = floatArrayOf(0.9f, 0.1f, 0f, 0.05f, 0.95f, 0f, 0f, 0.02f, 0.98f)
        var requested: Pair<Int, Int>? = null
        val actual = AdjustmentUniformBinder.requireColorMatrix(11, 17) { source, destination ->
            requested = source to destination
            reference
        }
        assertEquals(11 to 17, requested)
        assertArrayEquals(reference, actual, 0f)
    }

    @Test fun rec709PreviewPreflightNeedsNoNativeMatrix() {
        var called = false
        AdjustmentUniformBinder.validateColorTransform(VideoAdjustmentParams.default()) { _, _ ->
            called = true
            null
        }
        assertEquals(false, called)
    }

    @Test fun explicitLogPreviewPreflightFailsBeforeParamsReachGlWhenMatrixIsUnavailable() {
        val params = VideoAdjustmentParams.default().copy(inputLogProfile = LogProfile.SLOG3)
        assertTrue(params.hasActivePreviewEffect())
        val error = assertThrows(IllegalArgumentException::class.java) {
            AdjustmentUniformBinder.validateColorTransform(params) { _, _ -> null }
        }
        assertTrue(error.message.orEmpty().contains("source primaries 11 to destination primaries 17"))
    }

    @Test fun explicitLogPreviewPreflightRequestsInputThenOutputMatrixInDirection() {
        val params = VideoAdjustmentParams.default().copy(
            inputLogProfile = LogProfile.SLOG3,
            outputColorSpace = ColorSpaceProfile.REC_709
        )
        val requests = mutableListOf<Pair<Int, Int>>()
        AdjustmentUniformBinder.validateColorTransform(params) { source, destination ->
            requests += source to destination
            floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f)
        }
        assertEquals(listOf(11 to 17, 17 to 0), requests)
    }
}
