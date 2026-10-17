package com.riderapp.app.ui

/**
 * Shared helpers for the brick-12 Compose UI tests that drive the real
 * keyless app (docs/blueprint 04 acceptance; docs/VERIFICATION_RESULTS_BRICK11.md).
 *
 * All tests in this source set assume the repository's keyless baseline: no
 * `secrets.properties`, no `androidApp/google-services.json`. With owner
 * configuration present the setup-notice assertions no longer describe the
 * build and must be re-evaluated against accepting the configured flows (they
 * are verified manually per docs/PROJECT_STATUS.md device steps).
 */
object KeylessUiTestDefaults {
    const val NOTICE_TITLE = "Map setup required"

    /**
     * Stable substring of the map setup guidance the renderer surfaces
     * keyless (the renderer message constant on MapViewModel). Substring,
     * not full text, so wording tweaks do not detach the test from the
     * contract it checks.
     */
    const val NOTICE_BODY_SUFFIX = "secrets.properties"

    /** Throwaway credential for the honest sign-in failure path (never a real account). */
    const val TEST_EMAIL = "test@example.com"
    const val TEST_PASSWORD = "testpass123"
}
