package com.riderapp.app.core.common

/**
 * Injectable time source so freshness/age math is deterministic in tests.
 * Platform modules register the real implementation (D-009 layer rules:
 * injected clock for deterministic tests).
 */
fun interface AppClock {
    fun nowMillis(): Long
}
