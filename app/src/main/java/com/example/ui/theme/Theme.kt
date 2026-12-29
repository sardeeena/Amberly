package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class AmberlyExtendedColors(
    val secondaryBackground: Color,
    val border: Color,
    val mutedText: Color,
    val accentSoft: Color,
    val accentMuted: Color,
    val onAccentSoft: Color,
    val success: Color,
    val successSoft: Color,
    val onSuccessSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val onWarningSoft: Color,
    val error: Color,
    val errorSoft: Color,
    val onErrorSoft: Color,
    val tertiarySurface: Color,
)

private val LightExtendedColors = AmberlyExtendedColors(
    secondaryBackground = SecondaryBackground,
    border = WarmBorder,
    mutedText = MutedText,
    accentSoft = AccentContainerSoft,
    accentMuted = AccentContainerMuted,
    onAccentSoft = OnAccentContainer,
    success = SuccessGreen,
    successSoft = SuccessContainerSoft,
    onSuccessSoft = OnSuccessContainer,
    warning = WarningAmber,
    warningSoft = WarningContainerSoft,
    onWarningSoft = OnWarningContainer,
    error = ErrorCoral,
    errorSoft = ErrorContainerSoft,
    onErrorSoft = OnErrorContainer,
    tertiarySurface = TertiarySurface,
)

private val DarkExtendedColors = AmberlyExtendedColors(
    secondaryBackground = DarkSecondaryBackground,
    border = DarkBorder,
    mutedText = Color(0xFF8C857C),
    accentSoft = DarkAccentSoft,
    accentMuted = Color(0xFF4D3714),
    onAccentSoft = Color(0xFFFCC76A),
    success = Color(0xFF3CC289),
    successSoft = Color(0xFF153427),
    onSuccessSoft = Color(0xFF7BE0B4),
    warning = Color(0xFFEFB252),
    warningSoft = Color(0xFF3B2E16),
    onWarningSoft = Color(0xFFF7CE8B),
    error = Color(0xFFEB736F),
    errorSoft = Color(0xFF3D1D1C),
    onErrorSoft = Color(0xFFF5ACA9),
    tertiarySurface = Color(0xFF332E28),
)

val LocalAmberlyColors = staticCompositionLocalOf { LightExtendedColors }

private val AmberlyLightColorScheme = lightColorScheme(
    primary = PrimaryAccent,
    onPrimary = Color.White,
    primaryContainer = AccentContainerSoft,
    onPrimaryContainer = OnAccentContainer,
    secondary = SecondaryAccent,
    onSecondary = Color.White,
    secondaryContainer = SecondaryBackground,
    onSecondaryContainer = PrimaryText,
    tertiary = SuccessGreen,
    onTertiary = Color.White,
    tertiaryContainer = SuccessContainerSoft,
    onTertiaryContainer = OnSuccessContainer,
    background = PrimaryBackground,
    onBackground = PrimaryText,
    surface = SurfaceWhite,
    onSurface = PrimaryText,
    surfaceVariant = SecondaryBackground,
    onSurfaceVariant = SecondaryText,
    outline = WarmBorder,
    outlineVariant = TertiarySurface,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorContainerSoft,
    onErrorContainer = OnErrorContainer,
)

private val AmberlyDarkColorScheme = darkColorScheme(
    primary = PrimaryAccent,
    onPrimary = Color(0xFF2B1800),
    primaryContainer = DarkAccentSoft,
    onPrimaryContainer = Color(0xFFFCC76A),
    secondary = Color(0xFFECA23A),
    onSecondary = Color(0xFF2B1800),
    secondaryContainer = DarkSecondaryBackground,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = Color(0xFF3CC289),
    onTertiary = Color(0xFF0A291C),
    tertiaryContainer = Color(0xFF153427),
    onTertiaryContainer = Color(0xFF7BE0B4),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSecondaryBackground,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0xFF332E28),
    error = Color(0xFFEB736F),
    onError = Color(0xFF3B0E0D),
    errorContainer = Color(0xFF3D1D1C),
    onErrorContainer = Color(0xFFF5ACA9),
)

object AmberlyThemeDefaults {
    val colors: AmberlyExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAmberlyColors.current
}

@Composable
fun AmberlyTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) AmberlyDarkColorScheme else AmberlyLightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalAmberlyColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AmberlyTypography,
            shapes = AmberlyShapes,
            content = content,
        )
    }
}
