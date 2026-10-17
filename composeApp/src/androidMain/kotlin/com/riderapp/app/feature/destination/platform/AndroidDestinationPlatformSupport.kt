package com.riderapp.app.feature.destination.platform

import android.app.Application
import android.content.pm.PackageManager
import com.riderapp.app.feature.destination.DestinationPlatformSupport

/**
 * Android-side destination facts for brick 8, mirroring
 * [com.riderapp.app.feature.map.platform.AndroidMapPlatformSupport].
 *
 * Reports only *presence* of a usable credential and whether the owner has
 * verified the Routes API's Android restriction — never the key, the package
 * or the certificate value (D-021). Both values arrive from the untracked
 * `secrets.properties` file via Gradle manifest placeholders, so a
 * copied-but-unfilled example (`YOUR_…`) counts as unconfigured and shows the
 * setup state instead of a silently failing search.
 */
internal class AndroidDestinationPlatformSupport(
    private val app: Application,
) : DestinationPlatformSupport {
    override val isSearchSupported: Boolean = true

    override val isSearchConfigured: Boolean by lazy { hasUsableValue(PLACES_API_KEY_META) }

    override val searchUnavailableReason: String?
        get() =
            if (isSearchConfigured) {
                null
            } else {
                "Destination search isn't set up in this build. Add a Places API key (PLACES_API_KEY) to secrets.properties — see secrets.properties.example."
            }

    override val isRouteSupported: Boolean = true

    override val isRouteConfigured: Boolean by lazy {
        hasUsableValue(ROUTES_API_KEY_META) && readBoolean(ROUTES_MOBILE_RESTRICTION_VERIFIED_META)
    }

    override val routeUnavailableReason: String?
        get() =
            when {
                !hasUsableValue(ROUTES_API_KEY_META) -> {
                    "Route calculation isn't set up in this build. Add a Routes API key (ROUTES_API_KEY) to secrets.properties — see secrets.properties.example."
                }

                !readBoolean(ROUTES_MOBILE_RESTRICTION_VERIFIED_META) -> {
                    "Route calculation stays off until this build verifies that Google rejects requests with the wrong Android package or certificate. Set ROUTES_MOBILE_RESTRICTION_VERIFIED=true only after that check — see secrets.properties.example."
                }

                else -> {
                    null
                }
            }

    /** Whether a meta-data value is present and not the untouched `YOUR_…` template. */
    private fun hasUsableValue(metaKey: String): Boolean {
        val value = readString(metaKey)
        return !value.isNullOrBlank() && !value.startsWith(TEMPLATE_PREFIX)
    }

    private fun readString(metaKey: String): String? = metaData()?.getString(metaKey)

    /** Manifest booleans arrive as Boolean or String depending on how they were declared. */
    private fun readBoolean(metaKey: String): Boolean =
        when (val raw = metaData()?.get(metaKey)) {
            is Boolean -> raw
            is String -> raw.equals("true", ignoreCase = true)
            else -> false
        }

    private fun metaData() =
        try {
            app.packageManager
                .getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
                .metaData
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }

    companion object {
        /** Meta-data keys injected by Gradle from the untracked secrets.properties. */
        const val PLACES_API_KEY_META = "com.riderapp.places.API_KEY"
        const val ROUTES_API_KEY_META = "com.riderapp.routes.API_KEY"
        const val ROUTES_MOBILE_RESTRICTION_VERIFIED_META = "com.riderapp.routes.MOBILE_RESTRICTION_VERIFIED"

        /** secrets.properties.example template value — treated as unconfigured. */
        const val TEMPLATE_PREFIX = "YOUR_"
    }
}
