package com.example.model.adjustments.engine

data class GlErrorDrainResult(
    val drained: Boolean,
    val errorCodes: List<Int>,
    val reads: Int,
    val lastError: Int
)

/** Bounded GL error queue reader. Exhaustion is a failure, never equivalent to an empty queue. */
internal fun drainGlErrorQueue(
    getError: () -> Int,
    noError: Int,
    maxReads: Int = 32
): GlErrorDrainResult {
    require(maxReads > 0) { "maxReads must be positive" }
    val errors = ArrayList<Int>(minOf(maxReads, 8))
    repeat(maxReads) { index ->
        val error = getError()
        if (error == noError) return GlErrorDrainResult(true, errors, index + 1, error)
        errors += error
    }
    return GlErrorDrainResult(false, errors, maxReads, errors.last())
}

/** Compatibility accessor for existing callers that only need the final GL error value. */
internal fun drainGlErrors(getError: () -> Int, maxReads: Int = 32): Int =
    drainGlErrorQueue(getError, noError = android.opengl.GLES30.GL_NO_ERROR, maxReads = maxReads).lastError

internal fun requireHealthyGlProbe(
    stage: String,
    contextCurrent: Boolean,
    drain: GlErrorDrainResult
) {
    if (!contextCurrent) throw IllegalStateException("GL context unavailable during $stage; precision probe aborted.")
    if (!drain.drained) {
        val codes = drain.errorCodes.joinToString { "0x${it.toString(16)}" }
        val contextLost = drain.errorCodes.any { it == 0x0507 }
        throw IllegalStateException(
            "GL error queue did not clear during $stage (last=0x${drain.lastError.toString(16)}, " +
                "errors=[$codes], contextLost=$contextLost); precision probe aborted."
        )
    }
    if (drain.errorCodes.isNotEmpty()) {
        val codes = drain.errorCodes.joinToString { "0x${it.toString(16)}" }
        throw IllegalStateException("GL errors during $stage: [$codes]; precision probe aborted.")
    }
}
