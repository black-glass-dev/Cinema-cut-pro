package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/** Neutral OLED palette: keep viewer surroundings color-neutral for grading work. */
object CinemaColors {
    val Background = Color(0xFF08090B)
    val ViewportCanvas = Color(0xFF000000)
    val Surface = Color(0xFF101216)
    val SurfaceElevated = Color(0xFF171A20)
    val SurfaceCard = Color(0xFF1E222A)
    val Hairline = Color(0xFF282D37)
    val TextPrimary = Color(0xFFF2F4F8)
    val TextSecondary = Color(0xFF949CAB)
    val TextMuted = Color(0xFF606876)
    val AccentBlue = Color(0xFF0A84FF)
    val AccentContainer = Color(0xFF13263C)
    val Red = Color(0xFFFF453A)
    val Amber = Color(0xFFFFD60A)
    val Emerald = Color(0xFF30D158)

    // Compatibility aliases used throughout existing screens.
    val Ink = TextPrimary
    val Page = Background
    val LightGray = SurfaceCard
    val Button = SurfaceElevated
    val Muted = TextSecondary
    val SecondaryText = TextSecondary
    val Divider = Hairline
}

object EditorColors {
    val BackgroundDark = CinemaColors.Background
    val ViewportCanvas = CinemaColors.ViewportCanvas
    val SurfaceDark = CinemaColors.Surface
    val SurfaceElevated = CinemaColors.SurfaceElevated
    val SurfaceVariantDark = CinemaColors.SurfaceCard
    val SurfaceCard = CinemaColors.SurfaceCard
    val Hairline = CinemaColors.Hairline
    val AccentPrimary = CinemaColors.AccentBlue
    val AccentContainer = CinemaColors.AccentContainer
    val AccentSecondary = Color(0xFF2A303C)
    val TextPrimary = CinemaColors.TextPrimary
    val TextSecondary = CinemaColors.TextSecondary
    val TextDisabled = CinemaColors.TextMuted
    val Warning = CinemaColors.Amber
    val Error = CinemaColors.Red
    val Success = CinemaColors.Emerald
    val TrackVideo = Color(0xFF252A33)
    val TrackAudio = Color(0xFF27312F)
    val TrackAdjustment = Color(0xFF2B2A35)
    val TimelineBackground = CinemaColors.Background
    val Playhead = CinemaColors.Red
}
