package com.riderapp.app.feature.location

import com.riderapp.app.core.common.AppClock

/**
 * Freshness labels for a fix age, computed against an injected [AppClock].
 * Pure + deterministic so the UI never does time math inline and tests need
 * no real clock.
 */
object FixAgeFormat {
    const val JUST_NOW_SECONDS = 15L

    fun label(
        timestampMillis: Long,
        nowMillis: Long,
    ): String = labelFromAge(nowMillis - timestampMillis)

    fun labelFromAge(ageMillis: Long): String {
        val ageSeconds = ageMillis.coerceAtLeast(0L) / 1000L
        return when {
            ageSeconds < JUST_NOW_SECONDS -> "just now"
            ageSeconds < 60L -> "${ageSeconds}s ago"
            ageSeconds < 60L * 60L -> "${ageSeconds / 60L}m ago"
            else -> "${ageSeconds / (60L * 60L)}h ago"
        }
    }
}
