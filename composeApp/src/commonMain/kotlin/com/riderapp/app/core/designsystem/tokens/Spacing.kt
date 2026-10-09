package com.riderapp.app.core.designsystem.tokens

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing and shape tokens. Ride-critical UI will need large touch targets;
 * [TouchTargetMin] records the 48dp accessibility floor from the start.
 */
object Spacing {
    val Xxs: Dp = 2.dp
    val Xs: Dp = 4.dp
    val Sm: Dp = 8.dp
    val Md: Dp = 16.dp
    val Lg: Dp = 24.dp
    val Xl: Dp = 32.dp
    val Xxl: Dp = 48.dp
}

object Shape {
    val CornerRadiusSm: Dp = 8.dp
    val CornerRadiusMd: Dp = 12.dp
    val CornerRadiusLg: Dp = 16.dp
}

object Size {
    val TouchTargetMin: Dp = 48.dp
}
