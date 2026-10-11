package com.riderapp.app.core.designsystem.tokens

import kotlin.test.Test
import kotlin.test.assertTrue

class DesignTokensTest {
    @Test
    fun `spacing scale matches the blueprint scale`() {
        // Blueprint 01 §4: exactly 4/8/12/16/24/32, in order.
        val scale = listOf(Spacing.S4, Spacing.S8, Spacing.S12, Spacing.S16, Spacing.S24, Spacing.S32)
        val values = scale.map { it.value }
        assertTrue(scale.all { it.value > 0f }, "spacing steps must be positive")
        assertTrue(
            values == listOf(4f, 8f, 12f, 16f, 24f, 32f),
            "spacing scale must match the blueprint scale exactly: $values",
        )
    }

    @Test
    fun `hairline extension is below the smallest blueprint step`() {
        assertTrue(Spacing.S2.value > 0f, "hairline step must be positive")
        assertTrue(Spacing.S2 < Spacing.S4, "hairline (S2) must stay below S4")
    }

    @Test
    fun `touch target minimum meets accessibility floor`() {
        assertTrue(Size.TouchTargetMin.value >= 48f, "touch targets must be at least 48dp")
    }

    @Test
    fun `content max width keeps text readable on wide windows`() {
        assertTrue(Size.ContentMaxWidth.value in 320f..800f, "content cap must bound line length")
    }

    @Test
    fun `corner radii are positive and ordered`() {
        assertTrue(Shape.CornerRadiusSm.value > 0f)
        assertTrue(Shape.CornerRadiusMd > Shape.CornerRadiusSm)
        assertTrue(Shape.CornerRadiusLg > Shape.CornerRadiusMd)
        assertTrue(Shape.CornerRadiusPill >= Shape.CornerRadiusLg, "pill must round fully on small controls")
    }
}
