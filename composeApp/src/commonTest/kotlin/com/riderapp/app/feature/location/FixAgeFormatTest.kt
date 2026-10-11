package com.riderapp.app.feature.location

import kotlin.test.Test
import kotlin.test.assertEquals

class FixAgeFormatTest {
    @Test
    fun freshAgesReadAsJustNow() {
        assertEquals("just now", FixAgeFormat.labelFromAge(0L))
        assertEquals("just now", FixAgeFormat.labelFromAge(14_999L))
    }

    @Test
    fun secondsMinutesHoursBoundaries() {
        assertEquals("15s ago", FixAgeFormat.labelFromAge(15_000L))
        assertEquals("59s ago", FixAgeFormat.labelFromAge(59_999L))
        assertEquals("1m ago", FixAgeFormat.labelFromAge(60_000L))
        assertEquals("59m ago", FixAgeFormat.labelFromAge(59L * 60L * 1000L))
        assertEquals("1h ago", FixAgeFormat.labelFromAge(60L * 60L * 1000L))
        assertEquals("3h ago", FixAgeFormat.labelFromAge(3L * 60L * 60L * 1000L))
    }

    @Test
    fun negativeAgesClampInsteadOfReadingAsFuture() {
        assertEquals("just now", FixAgeFormat.labelFromAge(-5_000L))
    }

    @Test
    fun labelUsesInjectedClockDifference() {
        assertEquals("2m ago", FixAgeFormat.label(timestampMillis = 1_000L, nowMillis = 1_000L + 120_000L))
    }
}
