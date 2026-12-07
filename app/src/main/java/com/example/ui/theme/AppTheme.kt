package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val CinemaCutColorScheme = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF13263C),
    onPrimaryContainer = Color(0xFFDCEBFF),
    secondary = Color(0xFF2A303C),
    onSecondary = Color(0xFFF2F4F8),
    secondaryContainer = Color(0xFF1D222B),
    onSecondaryContainer = Color(0xFFF2F4F8),
    background = Color(0xFF08090B),
    onBackground = Color(0xFFF2F4F8),
    surface = Color(0xFF101216),
    onSurface = Color(0xFFF2F4F8),
    surfaceVariant = Color(0xFF191D24),
    onSurfaceVariant = Color(0xFF949CAB),
    error = Color(0xFFFF453A),
    onError = Color.White,
    outline = Color(0xFF2C323E),
    outlineVariant = Color(0xFF1F242E)
)

private fun numericStyle(size: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontWeight = weight, fontSize = size, fontFeatureSettings = "tnum")

private val CompactTypography = Typography(
    titleMedium = numericStyle(13.sp, FontWeight.Medium),
    titleSmall = numericStyle(11.5.sp, FontWeight.Medium),
    bodyMedium = numericStyle(12.sp),
    bodySmall = numericStyle(10.5.sp),
    labelMedium = numericStyle(10.sp, FontWeight.Medium),
    labelSmall = numericStyle(9.5.sp, FontWeight.Medium)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CinemaCutColorScheme,
        typography = CompactTypography,
        content = content
    )
}
