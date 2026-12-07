package com.example.model.adjustments

import kotlinx.serialization.Serializable

@Serializable
enum class LogProfile(val displayName: String) {
    NONE("None"),
    REC_709("Rec.709"),
    REC_2020("Rec.2020"),
    HLG("HLG"),
    PQ("PQ"),
    SLOG2("S-Log2"),
    SLOG3("S-Log3"),
    CLOG("C-Log"),
    CLOG2("C-Log2"),
    CLOG3("C-Log3"),
    VLOG("V-Log"),
    LOGC("LogC"),
    NLOG("N-Log"),
    DLOG("D-Log"),
    DLOG_M("DJI D-Log M"),
    BMD_FILM("BMD Film")
}

@Serializable
enum class ColorSpaceProfile(val displayName: String) {
    REC_709("Rec.709"),
    REC_2020("Rec.2020"),
    REC_2020_LINEAR("Rec.2020 Linear"),
    DCI_P3("DCI-P3"),
    ACES_AP0("ACES AP0"),
    ACES_AP1("ACES AP1"),
    SRGB("sRGB"),
    HLG("HLG"),
    PQ("PQ"),
    SONY_SGAMUT3("S-Gamut3"),
    SONY_SGAMUT3_CINE("S-Gamut3.Cine"),
    CANON_CINEMA_GAMUT("Canon Cinema Gamut"),
    ARRI_WIDE_GAMUT_3("ARRI Wide Gamut 3"),
    ARRI_WIDE_GAMUT_4("ARRI Wide Gamut 4"),
    APPLE_WIDE_GAMUT("Apple Wide Gamut"),
    FUJI_FGAMUT("F-Gamut"),
    DJI_DGAMUT("DJI D-Gamut"),
    RED_WIDE_GAMUT_RGB("RED Wide Gamut RGB"),
    BLACKMAGIC_WIDE_GAMUT("Blackmagic Wide Gamut"),
    DAVINCI_WIDE_GAMUT("DaVinci Wide Gamut")
}
