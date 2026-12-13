package com.example.ui.colorgrade

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.adjustments.Vector3
import com.example.model.adjustments.VideoAdjustmentParams

@Composable
internal fun ColorSectionCard(title: String, subtitle: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = rememberSystemAnimationsEnabled()
    var expanded by rememberSaveable(title) { mutableStateOf(true) }
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.fillMaxWidth().background(Color(0xFF10151D), shape)
            .border(0.75.dp, Color(0xFF273241), shape)
            .animateContentSize(if (motion) androidx.compose.animation.core.spring() else snap())
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { expanded = !expanded }
                .semantics { contentDescription = "$title section ${if (expanded) "expanded" else "collapsed"}" }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = Color(0xFFEAF0F8), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color(0xFF9BA8BA), fontSize = 10.sp)
            }
            Text(if (expanded) "−" else "+", color = Color(0xFF8FC3FF), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                content()
            }
        }
    }
}

@Composable
fun BalanceGradeTab(
    params: VideoAdjustmentParams,
    update: (String, (VideoAdjustmentParams) -> VideoAdjustmentParams) -> Unit,
    start: () -> Unit,
    end: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        ColorSectionCard("Shadows", "Color bias in darker image regions") {
            BalanceSlider("Red", params.shadowColorBalance.x, 0f, start, { v -> update("Shadow Red") { it.copy(shadowColorBalance = it.shadowColorBalance.copy(x = v)) } }, { update("Shadow Red reset") { it.copy(shadowColorBalance = it.shadowColorBalance.copy(x = 0f)) } }, { end("Shadow Red") })
            BalanceSlider("Green", params.shadowColorBalance.y, 0f, start, { v -> update("Shadow Green") { it.copy(shadowColorBalance = it.shadowColorBalance.copy(y = v)) } }, { update("Shadow Green reset") { it.copy(shadowColorBalance = it.shadowColorBalance.copy(y = 0f)) } }, { end("Shadow Green") })
            BalanceSlider("Blue", params.shadowColorBalance.z, 0f, start, { v -> update("Shadow Blue") { it.copy(shadowColorBalance = it.shadowColorBalance.copy(z = v)) } }, { update("Shadow Blue reset") { it.copy(shadowColorBalance = it.shadowColorBalance.copy(z = 0f)) } }, { end("Shadow Blue") })
        }
        ColorSectionCard("Midtones", "Color bias through the middle tonal range") {
            BalanceSlider("Red", params.midtoneColorBalance.x, 0f, start, { v -> update("Midtone Red") { it.copy(midtoneColorBalance = it.midtoneColorBalance.copy(x = v)) } }, { update("Midtone Red reset") { it.copy(midtoneColorBalance = it.midtoneColorBalance.copy(x = 0f)) } }, { end("Midtone Red") })
            BalanceSlider("Green", params.midtoneColorBalance.y, 0f, start, { v -> update("Midtone Green") { it.copy(midtoneColorBalance = it.midtoneColorBalance.copy(y = v)) } }, { update("Midtone Green reset") { it.copy(midtoneColorBalance = it.midtoneColorBalance.copy(y = 0f)) } }, { end("Midtone Green") })
            BalanceSlider("Blue", params.midtoneColorBalance.z, 0f, start, { v -> update("Midtone Blue") { it.copy(midtoneColorBalance = it.midtoneColorBalance.copy(z = v)) } }, { update("Midtone Blue reset") { it.copy(midtoneColorBalance = it.midtoneColorBalance.copy(z = 0f)) } }, { end("Midtone Blue") })
        }
        ColorSectionCard("Highlights", "Color bias in brighter image regions") {
            BalanceSlider("Red", params.highlightColorBalance.x, 0f, start, { v -> update("Highlight Red") { it.copy(highlightColorBalance = it.highlightColorBalance.copy(x = v)) } }, { update("Highlight Red reset") { it.copy(highlightColorBalance = it.highlightColorBalance.copy(x = 0f)) } }, { end("Highlight Red") })
            BalanceSlider("Green", params.highlightColorBalance.y, 0f, start, { v -> update("Highlight Green") { it.copy(highlightColorBalance = it.highlightColorBalance.copy(y = v)) } }, { update("Highlight Green reset") { it.copy(highlightColorBalance = it.highlightColorBalance.copy(y = 0f)) } }, { end("Highlight Green") })
            BalanceSlider("Blue", params.highlightColorBalance.z, 0f, start, { v -> update("Highlight Blue") { it.copy(highlightColorBalance = it.highlightColorBalance.copy(z = v)) } }, { update("Highlight Blue reset") { it.copy(highlightColorBalance = it.highlightColorBalance.copy(z = 0f)) } }, { end("Highlight Blue") })
        }
        ColorSectionCard("Channel multipliers", "Overall red, green and blue gain") {
            BalanceSlider("Red multiplier", params.redChannelMultiplier, 1f, start, { v -> update("Red multiplier") { it.copy(redChannelMultiplier = v) } }, { update("Red multiplier reset") { it.copy(redChannelMultiplier = 1f) } }, { end("Red multiplier") }, 0f..2f)
            BalanceSlider("Green multiplier", params.greenChannelMultiplier, 1f, start, { v -> update("Green multiplier") { it.copy(greenChannelMultiplier = v) } }, { update("Green multiplier reset") { it.copy(greenChannelMultiplier = 1f) } }, { end("Green multiplier") }, 0f..2f)
            BalanceSlider("Blue multiplier", params.blueChannelMultiplier, 1f, start, { v -> update("Blue multiplier") { it.copy(blueChannelMultiplier = v) } }, { update("Blue multiplier reset") { it.copy(blueChannelMultiplier = 1f) } }, { end("Blue multiplier") }, 0f..2f)
        }
    }
}

@Composable
private fun BalanceSlider(label: String, value: Float, neutral: Float, start: () -> Unit, change: (Float) -> Unit, reset: () -> Unit, end: () -> Unit, range: ClosedFloatingPointRange<Float> = -1f..1f) {
    ColorControlSlider(label, value, range, change, reset, start, end, Modifier.fillMaxWidth().padding(horizontal = 3.dp), valueFormatter = { String.format(java.util.Locale.US, if (neutral == 1f) "%.2f×" else "%+.2f", it) })
}

@Composable
fun EffectsGradeTab(
    params: VideoAdjustmentParams,
    update: (String, (VideoAdjustmentParams) -> VideoAdjustmentParams) -> Unit,
    start: () -> Unit,
    end: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        ColorSectionCard("Color presence", "Vibrance protects already-saturated colors; fade lifts the blacks") {
            EffectSlider("Vibrance", params.vibrance, -1f..1f, 0f, start, { v -> update("Vibrance") { p -> p.copy(vibrance = v) } }, { update("Vibrance reset") { it.copy(vibrance = 0f) } }, { end("Vibrance") })
            EffectSlider("Fade", params.fade, 0f..1f, 0f, start, { v -> update("Fade") { p -> p.copy(fade = v) } }, { update("Fade reset") { it.copy(fade = 0f) } }, { end("Fade") })
        }
        ColorSectionCard("Presence", "Local contrast and atmospheric contrast controls") {
            EffectSlider("Clarity", params.clarity, -1f..1f, 0f, start, { v -> update("Clarity") { p -> p.copy(clarity = v) } }, { update("Clarity reset") { it.copy(clarity = 0f) } }, { end("Clarity") })
            EffectSlider("Structure", params.structure, -1f..1f, 0f, start, { v -> update("Structure") { p -> p.copy(structure = v) } }, { update("Structure reset") { it.copy(structure = 0f) } }, { end("Structure") })
            EffectSlider("Dehaze", params.dehaze, -1f..1f, 0f, start, { v -> update("Dehaze") { p -> p.copy(dehaze = v) } }, { update("Dehaze reset") { it.copy(dehaze = 0f) } }, { end("Dehaze") })
        }
        ColorSectionCard("Vignette", "Edge falloff and shape") {
            EffectSlider("Amount", params.vignetteAmount, -1f..1f, 0f, start, { v -> update("Vignette Amount") { p -> p.copy(vignetteAmount = v) } }, { update("Vignette Amount reset") { it.copy(vignetteAmount = 0f) } }, { end("Vignette Amount") })
            EffectSlider("Midpoint", params.vignetteMidpoint, 0f..1f, .5f, start, { v -> update("Vignette Midpoint") { p -> p.copy(vignetteMidpoint = v) } }, { update("Vignette Midpoint reset") { it.copy(vignetteMidpoint = .5f) } }, { end("Vignette Midpoint") })
            EffectSlider("Feather", params.vignetteFeather, 0f..1f, .5f, start, { v -> update("Vignette Feather") { p -> p.copy(vignetteFeather = v) } }, { update("Vignette Feather reset") { it.copy(vignetteFeather = .5f) } }, { end("Vignette Feather") })
            EffectSlider("Roundness", params.vignetteRoundness, -1f..1f, 0f, start, { v -> update("Vignette Roundness") { p -> p.copy(vignetteRoundness = v) } }, { update("Vignette Roundness reset") { it.copy(vignetteRoundness = 0f) } }, { end("Vignette Roundness") })
        }
        ColorSectionCard("Film grain", "Fine-grain overlay and texture") {
            EffectSlider("Amount", params.grainAmount, 0f..1f, 0f, start, { v -> update("Grain Amount") { p -> p.copy(grainAmount = v) } }, { update("Grain Amount reset") { it.copy(grainAmount = 0f) } }, { end("Grain Amount") })
            EffectSlider("Size", params.grainSize, 0f..1f, .5f, start, { v -> update("Grain Size") { p -> p.copy(grainSize = v) } }, { update("Grain Size reset") { it.copy(grainSize = .5f) } }, { end("Grain Size") })
            EffectSlider("Roughness", params.grainRoughness, 0f..1f, .5f, start, { v -> update("Grain Roughness") { p -> p.copy(grainRoughness = v) } }, { update("Grain Roughness reset") { it.copy(grainRoughness = .5f) } }, { end("Grain Roughness") })
        }
        ColorSectionCard("Skin tone protection", "Restrains selected color changes around skin hues") {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show skin mask", Modifier.weight(1f), color = Color(0xFFDCE4EF), fontSize = 12.sp)
                Switch(checked = params.skinToneShowMask, onCheckedChange = { checked -> update("Skin tone mask") { current -> current.copy(skinToneShowMask = checked) } })
            }
            EffectSlider("Protection", params.skinToneProtection, 0f..1f, 0f, start, { v -> update("Skin tone protection") { p -> p.copy(skinToneProtection = v) } }, { update("Skin tone protection reset") { it.copy(skinToneProtection = 0f) } }, { end("Skin tone protection") })
        }
    }
}

@Composable
private fun EffectSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, neutral: Float, start: () -> Unit, change: (Float) -> Unit, reset: () -> Unit, end: () -> Unit) {
    ColorControlSlider(label, value, range, change, reset, start, end, Modifier.fillMaxWidth().padding(horizontal = 3.dp), valueFormatter = { String.format(java.util.Locale.US, if (range.start < 0f) "%+.2f" else "%.2f", it) })
}
