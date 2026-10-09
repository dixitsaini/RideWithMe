package com.riderapp.app.core.designsystem.tokens

import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens. Features reference these roles, never raw hex values.
 * Palette is a neutral dark-friendly base; brand refinement is a later, owner-led change.
 */
object ColorTokens {
    // Brand
    val BrandPrimaryLight = Color(0xFF1B4D3E)
    val BrandOnPrimaryLight = Color(0xFFFFFFFF)
    val BrandPrimaryContainerLight = Color(0xFFA9F2D4)
    val BrandOnPrimaryContainerLight = Color(0xFF002117)

    val BrandPrimaryDark = Color(0xFF8ED6B8)
    val BrandOnPrimaryDark = Color(0xFF00382A)
    val BrandPrimaryContainerDark = Color(0xFF00513D)
    val BrandOnPrimaryContainerDark = Color(0xFFA9F2D4)

    // Surfaces
    val SurfaceLight = Color(0xFFFBFDF8)
    val SurfaceVariantLight = Color(0xFFDCE5DC)
    val OnSurfaceLight = Color(0xFF191C1A)
    val OnSurfaceVariantLight = Color(0xFF414942)
    val BackgroundLight = Color(0xFFFBFDF8)
    val OnBackgroundLight = Color(0xFF191C1A)
    val OutlineLight = Color(0xFF717972)

    val SurfaceDark = Color(0xFF111412)
    val SurfaceVariantDark = Color(0xFF414942)
    val OnSurfaceDark = Color(0xFFE1E4DE)
    val OnSurfaceVariantDark = Color(0xFFC1C9C0)
    val BackgroundDark = Color(0xFF111412)
    val OnBackgroundDark = Color(0xFFE1E4DE)
    val OutlineDark = Color(0xFF8B938A)

    // Status: danger / warning / info (used by error & offline primitives)
    val DangerLight = Color(0xFFBA1A1A)
    val OnDangerLight = Color(0xFFFFFFFF)
    val DangerContainerLight = Color(0xFFFFDAD6)
    val OnDangerContainerLight = Color(0xFF410002)

    val DangerDark = Color(0xFFFFB4AB)
    val OnDangerDark = Color(0xFF690005)
    val DangerContainerDark = Color(0xFF93000A)
    val OnDangerContainerDark = Color(0xFFFFDAD6)

    val WarningLight = Color(0xFF7A5900)
    val WarningDark = Color(0xFFE8C05A)

    val InfoLight = Color(0xFF00639A)
    val InfoDark = Color(0xFF8FCDFF)
}
