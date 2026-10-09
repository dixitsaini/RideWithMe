package com.riderapp.app.core.designsystem.tokens

import kotlin.test.Test
import kotlin.test.assertTrue

class DesignTokensTest {
    @Test
    fun `spacing scale is strictly increasing and positive`() {
        val scale = listOf(Spacing.Xxs, Spacing.Xs, Spacing.Sm, Spacing.Md, Spacing.Lg, Spacing.Xl, Spacing.Xxl)
        assertTrue(scale.all { it.value > 0f })
        for (i in 1 until scale.size) {
            assertTrue(scale[i] > scale[i - 1], "spacing scale must increase at index $i")
        }
    }

    @Test
    fun `touch target minimum meets accessibility floor`() {
        assertTrue(Size.TouchTargetMin.value >= 48f, "touch targets must be at least 48dp")
    }

    @Test
    fun `corner radii are positive and ordered`() {
        assertTrue(Shape.CornerRadiusSm.value > 0f)
        assertTrue(Shape.CornerRadiusMd > Shape.CornerRadiusSm)
        assertTrue(Shape.CornerRadiusLg > Shape.CornerRadiusMd)
    }
}
