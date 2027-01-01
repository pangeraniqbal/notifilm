package com.notifilm.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class NotifilmExtendedColors(
    val readyGreen: Color = NotifilmColors.ReadyGreen,
    val readyGreenContainer: Color = NotifilmColors.ReadyGreenContainer,
    val upcomingAmber: Color = NotifilmColors.UpcomingAmber,
    val upcomingAmberContainer: Color = NotifilmColors.UpcomingAmberContainer,
    val alertCoral: Color = NotifilmColors.AlertCoral,
    val alertCoralContainer: Color = NotifilmColors.AlertCoralContainer,
    val heroStart: Color = NotifilmColors.HeroStart,
    val heroEnd: Color = NotifilmColors.HeroEnd,
    val bottomBar: Color = NotifilmColors.BottomBar,
    val surfaceElevated: Color = NotifilmColors.SurfaceElevated,
    val textPrimary: Color = NotifilmColors.TextPrimary,
    val textSecondary: Color = NotifilmColors.TextSecondary,
    val textMuted: Color = NotifilmColors.TextMuted,
    val divider: Color = NotifilmColors.Divider,
)

val LocalNotifilmColors = staticCompositionLocalOf { NotifilmExtendedColors() }

private val NotifilmDarkColorScheme = darkColorScheme(
    primary = NotifilmColors.Primary,
    onPrimary = NotifilmColors.OnPrimary,
    primaryContainer = NotifilmColors.PrimaryContainer,
    onPrimaryContainer = NotifilmColors.OnPrimaryContainer,
    secondary = NotifilmColors.ReadyGreen,
    onSecondary = NotifilmColors.OnPrimary,
    secondaryContainer = NotifilmColors.ReadyGreenContainer,
    onSecondaryContainer = NotifilmColors.ReadyGreen,
    tertiary = NotifilmColors.UpcomingAmber,
    onTertiary = NotifilmColors.OnPrimary,
    tertiaryContainer = NotifilmColors.UpcomingAmberContainer,
    onTertiaryContainer = NotifilmColors.UpcomingAmber,
    error = NotifilmColors.AlertCoral,
    onError = NotifilmColors.OnPrimary,
    errorContainer = NotifilmColors.AlertCoralContainer,
    onErrorContainer = NotifilmColors.AlertCoral,
    background = NotifilmColors.Background,
    onBackground = NotifilmColors.TextPrimary,
    surface = NotifilmColors.Surface,
    onSurface = NotifilmColors.TextPrimary,
    surfaceVariant = NotifilmColors.SurfaceVariant,
    onSurfaceVariant = NotifilmColors.TextSecondary,
    surfaceContainerLowest = NotifilmColors.Background,
    surfaceContainerLow = NotifilmColors.BottomBar,
    surfaceContainer = NotifilmColors.Surface,
    surfaceContainerHigh = NotifilmColors.SurfaceVariant,
    surfaceContainerHighest = NotifilmColors.SurfaceElevated,
    outline = NotifilmColors.Outline,
    outlineVariant = NotifilmColors.Divider,
)

object NotifilmThemeTokens {
    val colors: NotifilmExtendedColors
        @Composable
        get() = LocalNotifilmColors.current
}

@Composable
fun NotifilmTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalNotifilmColors provides NotifilmExtendedColors(),
    ) {
        MaterialTheme(
            colorScheme = NotifilmDarkColorScheme,
            typography = NotifilmTypography,
            shapes = NotifilmShapes,
            content = content,
        )
    }
}
