package com.riderapp.app.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.riderapp.app.core.designsystem.tokens.ColorTokens
import com.riderapp.app.core.designsystem.tokens.Spacing

private val LightColorScheme =
    lightColorScheme(
        primary = ColorTokens.BrandPrimaryLight,
        onPrimary = ColorTokens.BrandOnPrimaryLight,
        primaryContainer = ColorTokens.BrandPrimaryContainerLight,
        onPrimaryContainer = ColorTokens.BrandOnPrimaryContainerLight,
        background = ColorTokens.BackgroundLight,
        onBackground = ColorTokens.OnBackgroundLight,
        surface = ColorTokens.SurfaceLight,
        onSurface = ColorTokens.OnSurfaceLight,
        surfaceVariant = ColorTokens.SurfaceVariantLight,
        onSurfaceVariant = ColorTokens.OnSurfaceVariantLight,
        outline = ColorTokens.OutlineLight,
        error = ColorTokens.DangerLight,
        onError = ColorTokens.OnDangerLight,
        errorContainer = ColorTokens.DangerContainerLight,
        onErrorContainer = ColorTokens.OnDangerContainerLight,
    )

private val DarkColorScheme =
    darkColorScheme(
        primary = ColorTokens.BrandPrimaryDark,
        onPrimary = ColorTokens.BrandOnPrimaryDark,
        primaryContainer = ColorTokens.BrandPrimaryContainerDark,
        onPrimaryContainer = ColorTokens.BrandOnPrimaryContainerDark,
        background = ColorTokens.BackgroundDark,
        onBackground = ColorTokens.OnBackgroundDark,
        surface = ColorTokens.SurfaceDark,
        onSurface = ColorTokens.OnSurfaceDark,
        surfaceVariant = ColorTokens.SurfaceVariantDark,
        onSurfaceVariant = ColorTokens.OnSurfaceVariantDark,
        outline = ColorTokens.OutlineDark,
        error = ColorTokens.DangerDark,
        onError = ColorTokens.OnDangerDark,
        errorContainer = ColorTokens.DangerContainerDark,
        onErrorContainer = ColorTokens.OnDangerContainerDark,
    )

private val AppTypography =
    Typography(
        displaySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                lineHeight = 44.sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                lineHeight = 36.sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.5.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.25.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
    )

/**
 * App theme wrapper exposing semantic tokens through Material3.
 * Follows the system dark/light setting; forced-theme override is a later concern.
 */
@Composable
fun RiderAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = AppTypography,
        content = content,
    )
}

/** Exposed for tests and future window-level insets handling. */
object ThemeDefaults {
    val contentPadding = Spacing.Md
}
