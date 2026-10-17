package com.riderapp.app.ui

import androidx.compose.ui.geometry.Rect

/**
 * The brick-11 regression contract as pure geometry: the map setup notice
 * text must not intersect the planner's opaque cards. Bounds come from the
 * runtime semantics tree, so a composable that merely exists is never enough
 * — the assertion fails if the notice is covered again (top-aligned inside
 * the overlay cards was the demonstrated defect).
 */
internal fun Rect.overlaps(other: Rect): Boolean = left < other.right && right > other.left && top < other.bottom && bottom > other.top
