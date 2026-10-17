package com.riderapp.app.feature.trips.domain

/**
 * The user-facing label of a recorded trip (brick 10).
 *
 * Rules kept pure and unit-testable so both the rename use case and the UI
 * agree on exactly one contract:
 * - The accepted name is the trimmed input.
 * - A blank result, or anything longer than [MAX_LENGTH], is rejected — the
 *   caller surfaces the rejection; nothing is silently replaced with a label
 *   that was never the user's choice (no fabricated trip names, and honest
 *   failure over silent correction).
 */
object TripNameRules {
    /** Same bound as the profile displayName (brick 4 validation). */
    const val MAX_LENGTH: Int = 50

    /**
     * Normalises [input] (trim, no filtering beyond whitespace) or returns
     * null when it must be rejected. Never fabricates a fallback name.
     */
    fun normalizeOrReject(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length > MAX_LENGTH) return null
        return trimmed
    }
}
