package com.example.ui.colorgrade

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected

@Composable
fun ColorPageTabs(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    tabs: List<String>,
    modifier: Modifier = Modifier,
    modifiedTabs: Set<Int> = emptySet()
) {
    val systemAnimationsEnabled = rememberSystemAnimationsEnabled()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(Color(0xFF0C0E12))
            .drawBottomHairline(Color(0xFF232832))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, title ->
            val selected = selectedTab == index
            val interactions = remember(index) { MutableInteractionSource() }
            val pressed by interactions.collectIsPressedAsState()
            val pillShape = RoundedCornerShape(7.dp)
            val pillColor by animateColorAsState(
                if (selected) Color(0xFF1F2530) else Color.Transparent,
                animationSpec = if (systemAnimationsEnabled) tween(120) else snap(),
                label = "tab-pill-color"
            )
            val textColor by animateColorAsState(
                if (selected) Color(0xFFF5F7FA) else Color(0xFF7E8796),
                animationSpec = if (systemAnimationsEnabled) tween(120) else snap(),
                label = "tab-text-color"
            )
            val scale by animateFloatAsState(
                if (pressed) 0.96f else 1f,
                if (systemAnimationsEnabled) spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow) else snap(),
                label = "tab-press-scale"
            )
            Row(
                modifier = Modifier
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(pillShape)
                    .background(pillColor)
                    .then(if (selected) Modifier.border(0.75.dp, Color(0xFF3A4354), pillShape) else Modifier)
                    .semantics { this.selected = selected }
                    .clickable(interactionSource = interactions, indication = null) { onTabSelected(index) }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = title,
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
                if (index in modifiedTabs) {
                    Box(Modifier.size(4.dp).clip(RoundedCornerShape(50)).background(Color(0xFF0A84FF)))
                }
            }
        }
    }
}

private fun Modifier.drawBottomHairline(color: Color): Modifier = this.then(
    Modifier.drawBehind {
        drawLine(color, androidx.compose.ui.geometry.Offset(0f, size.height - 0.5.dp.toPx()), androidx.compose.ui.geometry.Offset(size.width, size.height - 0.5.dp.toPx()), strokeWidth = 0.5.dp.toPx())
    }
)
