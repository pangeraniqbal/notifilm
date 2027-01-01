package com.notifilm.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Exact Midnight Indigo color tokens derived from the Notifilm Design Guideline.
 */
object NotifilmColors {
    // Core dark canvas & surfaces
    val Background = Color(0xFF0E101D)
    val Surface = Color(0xFF1A1D30)
    val SurfaceElevated = Color(0xFF252942)
    val SurfaceVariant = Color(0xFF21253B)
    val BottomBar = Color(0xFF121424)
    val Divider = Color(0xFF252A44)
    val Outline = Color(0xFF313654)

    // Hero card ("Siap ditonton" primary highlight)
    val HeroStart = Color(0xFF3D3887)
    val HeroEnd = Color(0xFF302B6D)

    // Brand primary accent (Periwinkle Lavender)
    val Primary = Color(0xFFBDB8FF)
    val OnPrimary = Color(0xFF111322)
    val PrimaryContainer = Color(0xFF343072)
    val OnPrimaryContainer = Color(0xFFECEBFF)

    // Semantic status colors
    val ReadyGreen = Color(0xFF6EE7A6)
    val ReadyGreenContainer = Color(0x246EE7A6)
    val UpcomingAmber = Color(0xFFF5BA54)
    val UpcomingAmberContainer = Color(0x24F5BA54)
    val AlertCoral = Color(0xFFF27D83)
    val AlertCoralContainer = Color(0x24F27D83)

    // Typography hierarchy
    val TextPrimary = Color(0xFFF4F5FA)
    val TextSecondary = Color(0xFF9BA0B8)
    val TextMuted = Color(0xFF6E738E)

    // Poster fallback palette (matches geometric placeholder cards in Design Guideline)
    val PosterViolet = Color(0xFF5D54C8)
    val PosterRose = Color(0xFFB64D6E)
    val PosterTeal = Color(0xFF1E7C8E)
    val PosterOchre = Color(0xFFA66622)
    val PosterForest = Color(0xFF477E4F)

    val PosterFallbackPalette: List<Color> = listOf(
        PosterViolet,
        PosterRose,
        PosterTeal,
        PosterOchre,
        PosterForest,
    )
}
