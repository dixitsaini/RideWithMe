package com.riderapp.app.feature.destination.data

/**
 * Build-time configuration for the Routes API client (brick 8, D-043).
 *
 * The values come from manifest meta-data injected by Gradle from the untracked
 * `secrets.properties`; they are never logged, persisted or exposed to the UI.
 * Presence is what [GoogleRoutesRouteProvider] gates on — not a hardcoded key
 * and not a silently-fabricated route.
 *
 * The owner must set [androidRestrictionVerified] to true only after confirming
 * (in Google Cloud, against a real request) that the Routes API rejects a
 * request carrying the wrong `X-Android-Package`/`X-Android-Cert` identifiers.
 * Until then the provider refuses to send the key at all: an unrestricted
 * client key in an APK is not an acceptable trade for "the map draws a line".
 */
data class RoutesApiConfig(
    /** Routes API key; null/blank means the build has no route credential. */
    val apiKey: String?,
    /** Owner-confirmed: Google enforces Android app restrictions on this endpoint. */
    val androidRestrictionVerified: Boolean,
    /** `Context.getPackageName()`, sent as `X-Android-Package`. */
    val androidPackage: String?,
    /** Signing-cert SHA-1, hex without separators, sent as `X-Android-Cert`. */
    val androidCertSha1: String?,
) {
    val isUsable: Boolean
        get() = !apiKey.isNullOrBlank() && androidRestrictionVerified && !androidPackage.isNullOrBlank() && !androidCertSha1.isNullOrBlank()

    /**
     * Human-readable reason routing is off in this build, or null when it is
     * usable. Mentions nothing about the credential value itself.
     */
    fun refuseReason(): String? =
        when {
            apiKey.isNullOrBlank() -> {
                "Route calculation isn't enabled in this build. Add a Routes API key (see secrets.properties.example)."
            }

            !androidRestrictionVerified -> {
                "Route calculation stays off until this build verifies that Google rejects requests with the wrong Android package or certificate. Set ROUTES_MOBILE_RESTRICTION_VERIFIED=true only after that check (see secrets.properties.example)."
            }

            androidPackage.isNullOrBlank() || androidCertSha1.isNullOrBlank() -> {
                "Route calculation can't prove which app is calling. Rebuild from a signed Android app."
            }

            else -> {
                null
            }
        }
}
