package com.example.ui.export

import com.example.timeline.export.model.ExportColorSettings

/** SDR Main10 is disabled until the SDR effect graph preserves >8-bit intermediate samples. */
internal fun canSelectRec2020Sdr10Bit(): Boolean = false

internal fun canSelectMain10ForCurrentColorMode(
    exportHdr: Boolean,
    colorOutput: ExportColorSettings.ColorOutput
): Boolean = exportHdr && colorOutput in setOf(
    ExportColorSettings.ColorOutput.HLG,
    ExportColorSettings.ColorOutput.PQ
)
