package com.riderapp.app.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.riderapp.app.core.designsystem.tokens.ColorTokens
import com.riderapp.app.core.designsystem.tokens.Shape
import com.riderapp.app.core.designsystem.tokens.Spacing

internal val LightColorScheme =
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
        outlineVariant = ColorTokens.OutlineVariantLight,
        error = ColorTokens.DangerLight,
        onError = ColorTokens.OnDangerLight,
        errorContainer = ColorTokens.DangerContainerLight,
        onErrorContainer = ColorTokens.OnDangerContainerLight,
    )

internal val DarkColorScheme =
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
        outlineVariant = ColorTokens.OutlineVariantDark,
        error = ColorTokens.DangerDark,
        onError = ColorTokens.OnDangerDark,
        errorContainer = ColorTokens.DangerContainerDark,
        onErrorContainer = ColorTokens.OnDangerContainerDark,
    )

/**
 * Semantic color roles that Material3's [androidx.compose.material3.ColorScheme]
 * has no slot for (blueprint 01 §4, 07 §7.2): success, warning, info, data
 * freshness (live/stale/unavailable) and elevated surfaces. Read through
 * [appColorExtras]; never reference ColorTokens directly in features.
 *
 * Freshness colors must never be the only signal — always pair them with a
 * text label (blueprint 01 §4).
 */
data class AppColorExtras(
    val success: Color,
    val warning: Color,
    val info: Color,
    val live: Color,
    val stale: Color,
    val unavailable: Color,
    val surfaceElevated: Color,
)

internal val LightColorExtras =
    AppColorExtras(
        success = ColorTokens.SuccessLight,
        warning = ColorTokens.WarningLight,
        info = ColorTokens.InfoLight,
        live = ColorTokens.LiveLight,
        stale = ColorTokens.StaleLight,
        unavailable = ColorTokens.UnavailableLight,
        surfaceElevated = ColorTokens.SurfaceElevatedLight,
    )

internal val DarkColorExtras =
    AppColorExtras(
        success = ColorTokens.SuccessDark,
        warning = ColorTokens.WarningDark,
        info = ColorTokens.InfoDark,
        live = ColorTokens.LiveDark,
        stale = ColorTokens.StaleDark,
        unavailable = ColorTokens.UnavailableDark,
        surfaceElevated = ColorTokens.SurfaceElevatedDark,
    )

/** Current extended semantic colors; provided by [RiderAppTheme]. */
val LocalAppColorExtras = staticCompositionLocalOf { LightColorExtras }

/** Accessor for the extended semantic color roles outside the theme package. */
@Composable
fun appColorExtras(): AppColorExtras = LocalAppColorExtras.current

/**
 * Typography roles (blueprint 01 §4, 07 §7.2). M3 slot → role:
 * - displaySmall → display (app identity / hero)
 * - headlineMedium/Small → headline
 * - titleLarge → screen title (also TopAppBar)
 * - titleMedium → section title
 * - bodyLarge/Medium → body / supporting text
 * - bodySmall → caption
 * - labelLarge → button and prominent labels
 * - labelMedium/Small → compact labels
 *
 * All sizes are Sp units so user font-scale settings are respected.
 */
internal val AppTypography =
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
        headlineSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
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
        titleSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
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
        bodySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.4.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.5.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.5.sp,
            ),
    )

private val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(Shape.CornerRadiusSm),
        small = RoundedCornerShape(Shape.CornerRadiusSm),
        medium = RoundedCornerShape(Shape.CornerRadiusMd),
        large = RoundedCornerShape(Shape.CornerRadiusLg),
        extraLarge = RoundedCornerShape(Shape.CornerRadiusLg),
    )

/**
 * App theme wrapper exposing semantic tokens through Material3 plus the
 * extended roles in [LocalAppColorExtras]. Follows the system dark/light
 * setting by default (blueprint 01 §5); [darkTheme] exists for tests and a
 * future explicit user override.
 */
@Composable
fun RiderAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAppColorExtras provides if (darkTheme) DarkColorExtras else LightColorExtras) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** Exposed for tests and future window-level insets handling. */
object ThemeDefaults {
    val contentPadding = Spacing.S16
}
