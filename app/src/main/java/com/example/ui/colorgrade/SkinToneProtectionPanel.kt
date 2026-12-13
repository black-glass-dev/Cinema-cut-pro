package com.example.ui.colorgrade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.adjustments.VideoAdjustmentParams
import com.example.ui.ColorAdjustmentViewModel

@Composable
fun SkinToneProtectionPanel(params: VideoAdjustmentParams, viewModel: ColorAdjustmentViewModel, modifier: Modifier = Modifier) {
    ColorSectionCard("Skin tone protection", "Preserve skin hues while adjusting the rest of the image", modifier) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Show matte")
            Switch(checked = params.skinToneShowMask, onCheckedChange = { viewModel.updateAdjustmentParam("skinToneShowMask", if (it) 1f else 0f) })
            ColorControlSlider("Protection", params.skinToneProtection, 0f..1f,
                { viewModel.updateAdjustmentParamLive("skinToneProtection", it) },
                { viewModel.updateAdjustmentParam("skinToneProtection", 0f) },
                { viewModel.beginAdjustmentDrag() }, { viewModel.endAdjustmentDrag("Skin tone protection") })
            ColorControlSlider("Hue center", params.skinToneHueCenter, 0f..1f,
                { viewModel.updateAdjustmentParamLive("skinToneHueCenter", it) },
                { viewModel.updateAdjustmentParam("skinToneHueCenter", .083f) },
                { viewModel.beginAdjustmentDrag() }, { viewModel.endAdjustmentDrag("Skin hue center") })
            ColorControlSlider("Hue width", params.skinToneHueWidth, .01f.. .2f,
                { viewModel.updateAdjustmentParamLive("skinToneHueWidth", it) },
                { viewModel.updateAdjustmentParam("skinToneHueWidth", .05f) },
                { viewModel.beginAdjustmentDrag() }, { viewModel.endAdjustmentDrag("Skin hue width") })
        }
    }
}
