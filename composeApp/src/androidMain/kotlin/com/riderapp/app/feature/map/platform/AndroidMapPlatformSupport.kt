package com.riderapp.app.feature.map.platform

import android.app.Application
import android.content.pm.PackageManager
import com.riderapp.app.feature.map.MapCapabilities
import com.riderapp.app.feature.map.MapPlatformSupport

/**
 * Android-side map facts for the shared [MapViewModel].
 *
 * [isConfigurationPresent] reads only whether a *usable* Maps SDK key meta-data
 * value exists — the value itself is never logged, persisted, or handed to the
 * UI (D-021). The build injects the value from the untracked
 * `secrets.properties` file; blank (no local file) and the untouched
 * `YOUR_…` template both count as "not configured", so a copied-but-unfilled
 * example shows the setup state instead of a broken map.
 */
internal class AndroidMapPlatformSupport(
    private val app: Application,
) : MapPlatformSupport {
    override val capabilities =
        MapCapabilities(
            providerName = "Google Maps (Android)",
            supportsTilt = true,
            supportsRotation = true,
            supportsDarkStyle = true,
        )

    override val isRendererAvailable: Boolean = true

    override val isConfigurationPresent: Boolean by lazy { hasUsableApiKey() }

    override val unavailableReason: String? = null

    private fun hasUsableApiKey(): Boolean {
        val value =
            try {
                app.packageManager
                    .getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
                    .metaData
                    ?.getString(API_KEY_META)
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        return !value.isNullOrBlank() && !value.startsWith(TEMPLATE_PREFIX)
    }

    companion object {
        /** Google Maps SDK for Android key meta-data name (official). */
        const val API_KEY_META = "com.google.android.geo.API_KEY"

        /** secrets.properties.example template value — treated as unconfigured. */
        const val TEMPLATE_PREFIX = "YOUR_"
    }
}
