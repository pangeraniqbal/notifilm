package com.notifilm.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val NotifilmFontFamily = FontFamily.SansSerif

val NotifilmTypography = Typography(
    // Large screen headers: "Notifilm", "Jadwal", "Koleksiku", "Pernah nonton yang mana?"
    headlineLarge = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    // Detail title & sheet headlines: "Kota Neon", "Terakhir nonton sampai mana?"
    headlineMedium = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    // Hero card title: "Langit Kedua"
    titleLarge = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    // Section headers: "Siap ditonton (2)", "Januari 2027", "Lupa judulnya?"
    titleMedium = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.1).sp,
    ),
    // Compact card titles & buttons: "Kota Neon", "Season 1", "Sudah saya tonton"
    titleSmall = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    // Primary body / subtitles
    bodyLarge = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    // Secondary metadata: "Season 2 · 9 Jan", "Belum ditonton · rilis 2025"
    bodyMedium = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    // Poster captions in 3-col grid & subtle metadata
    bodySmall = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    // Chips, pill buttons, countdown badges
    labelLarge = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    // Bottom nav labels & compact status tags
    labelMedium = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = NotifilmFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)
