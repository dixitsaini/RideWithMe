package com.riderapp.app.core.designsystem.tokens

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing tokens following the blueprint scale exactly (blueprint 01 §4):
 * 4 / 8 / 12 / 16 / 24 / 32 dp, named by their value so call sites are
 * unambiguous. [S2] is a documented hairline extension for dividers and thin
 * visual separations only. Feature code must use these tokens, never raw dp
 * values, so spacing stays consistent across screens.
 */
object Spacing {
    /** Hairline (documented extension below the blueprint scale): dividers only. */
    val S2: Dp = 2.dp

    val S4: Dp = 4.dp
    val S8: Dp = 8.dp
    val S12: Dp = 12.dp
    val S16: Dp = 16.dp
    val S24: Dp = 24.dp
    val S32: Dp = 32.dp
}

/**
 * Shape roles (blueprint 07 §7.2): small controls, cards/sheets, dialogs, pills.
 * MaterialTheme's Shapes are wired to these in the theme; components should use
 * MaterialTheme.shapes rather than constructing corner radii inline.
 */
object Shape {
    /** Small controls: buttons, chips, text fields. */
    val CornerRadiusSm: Dp = 8.dp

    /** Cards and sheets. */
    val CornerRadiusMd: Dp = 12.dp

    /** Dialogs and large surfaces. */
    val CornerRadiusLg: Dp = 16.dp

    /** Pills and fully rounded chips (clamped to half the component height). */
    val CornerRadiusPill: Dp = 50.dp
}

object Size {
    /** Accessibility floor for interactive touch targets (blueprint 01 §4). */
    val TouchTargetMin: Dp = 48.dp

    /** Inline/compact loading indicator diameter (search + route preview rows). */
    val IndicatorSm: Dp = 20.dp

    /** Standard loading indicator diameter. */
    val IndicatorMd: Dp = 48.dp

    /**
     * Max readable width for centered content columns on wide windows
     * (tablet/desktop/landscape). Not a screen-size assumption: content
     * still fills narrower screens.
     */
    val ContentMaxWidth: Dp = 480.dp
}
