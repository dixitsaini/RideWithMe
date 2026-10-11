package com.riderapp.app.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Accessibility contrast checks (WCAG 2.1 AA) against the real token values in
 * both themes. Text pairs must reach 4.5:1; non-text UI (borders/outlines)
 * must reach 3:1. These guard the design system itself — if a token changes,
 * a failing pair is caught here before it reaches a screen.
 */
class ThemeContrastTest {
    private fun relativeLuminance(color: Color): Float {
        fun channel(value: Float): Float =
            if (value <= 0.03928f) {
                value / 12.92f
            } else {
                ((value + 0.055f) / 1.055f).pow(2.4f)
            }
        return 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)
    }

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Float {
        val fg = relativeLuminance(foreground)
        val bg = relativeLuminance(background)
        val (lighter, darker) = if (fg > bg) fg to bg else bg to fg
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun assertReadableText(
        label: String,
        foreground: Color,
        background: Color,
    ) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(ratio >= 4.5f, "$label contrast $ratio:1 must reach WCAG AA 4.5:1")
    }

    private fun assertReadableUi(
        label: String,
        foreground: Color,
        background: Color,
    ) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(ratio >= 3f, "$label contrast $ratio:1 must reach WCAG AA 3:1 for UI")
    }

    @Test
    fun `light theme text pairs meet WCAG AA`() {
        val scheme = LightColorScheme
        assertReadableText("onBackground/background", scheme.onBackground, scheme.background)
        assertReadableText("onSurface/surface", scheme.onSurface, scheme.surface)
        assertReadableText("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface)
        assertReadableText("onSurfaceVariant/background", scheme.onSurfaceVariant, scheme.background)
        assertReadableText("onPrimary/primary", scheme.onPrimary, scheme.primary)
        assertReadableText("onError/error", scheme.onError, scheme.error)
    }

    @Test
    fun `dark theme text pairs meet WCAG AA`() {
        val scheme = DarkColorScheme
        assertReadableText("onBackground/background", scheme.onBackground, scheme.background)
        assertReadableText("onSurface/surface", scheme.onSurface, scheme.surface)
        assertReadableText("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface)
        assertReadableText("onSurfaceVariant/background", scheme.onSurfaceVariant, scheme.background)
        assertReadableText("onPrimary/primary", scheme.onPrimary, scheme.primary)
        assertReadableText("onError/error", scheme.onError, scheme.error)
    }

    @Test
    fun `light status colors are readable on surfaces`() {
        assertReadableText("success/surface", LightColorExtras.success, LightColorScheme.surface)
        assertReadableText("warning/surface", LightColorExtras.warning, LightColorScheme.surface)
        assertReadableText("info/surface", LightColorExtras.info, LightColorScheme.surface)
        assertReadableText("live/surface", LightColorExtras.live, LightColorScheme.surface)
        assertReadableText("stale/surface", LightColorExtras.stale, LightColorScheme.surface)
        assertReadableText("unavailable/surface", LightColorExtras.unavailable, LightColorScheme.surface)
    }

    @Test
    fun `dark status colors are readable on surfaces`() {
        assertReadableText("success/surface", DarkColorExtras.success, DarkColorScheme.surface)
        assertReadableText("warning/surface", DarkColorExtras.warning, DarkColorScheme.surface)
        assertReadableText("info/surface", DarkColorExtras.info, DarkColorScheme.surface)
        assertReadableText("live/surface", DarkColorExtras.live, DarkColorScheme.surface)
        assertReadableText("stale/surface", DarkColorExtras.stale, DarkColorScheme.surface)
        assertReadableText("unavailable/surface", DarkColorExtras.unavailable, DarkColorScheme.surface)
    }

    @Test
    fun `outlines are distinguishable from surfaces in both themes`() {
        assertReadableUi("outline/surface (light)", LightColorScheme.outline, LightColorScheme.surface)
        assertReadableUi("outline/surface (dark)", DarkColorScheme.outline, DarkColorScheme.surface)
    }

    @Test
    fun `light and dark themes are distinct configurations`() {
        assertNotEquals(LightColorScheme.background, DarkColorScheme.background, "themes must differ in background")
        assertNotEquals(LightColorExtras.live, DarkColorExtras.live, "themes must differ in status colors")
    }
}
