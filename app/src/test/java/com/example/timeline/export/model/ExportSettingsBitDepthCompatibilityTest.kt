package com.example.timeline.export.model

import com.example.timeline.export.preset.SocialExportPresets
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportSettingsBitDepthCompatibilityTest {
    @Test
    fun legacyJsonWithoutBitDepthLoadsAsEightBit() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val current = SocialExportPresets.youtube1080p("project", "legacy")
        val withBitDepth = json.encodeToString(current)
        val legacy = withBitDepth.replace(",\"bitDepth\":8", "")

        val restored = json.decodeFromString<ExportSettings>(legacy)

        assertEquals(8, restored.bitDepth)
    }
}
