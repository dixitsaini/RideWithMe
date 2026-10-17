package com.riderapp.app.feature.destination.platform

import android.app.Application
import android.content.pm.PackageManager
import java.security.MessageDigest

/**
 * Read-only credential material for the brick 8 destination providers (D-043).
 *
 * Split from [AndroidDestinationPlatformSupport] on purpose: that class answers
 * UI-facing "is it set up?" questions without exposing anything; this one hands
 * the actual key/package/certificate to the provider adapters that must put
 * them on the wire. Neither value is ever logged, persisted or passed to
 * Compose state, and both classes share the same meta-data keys so a build can
 * never report "configured" while the provider sees nothing.
 */
internal class AndroidDestinationCredentials(
    private val app: Application,
) {
    /** Places key for the autocomplete SDK; null when absent/template. */
    val placesApiKey: String? by lazy { usableValue(AndroidDestinationPlatformSupport.PLACES_API_KEY_META) }

    /** Routes key for the computeRoutes web service; null when absent/template. */
    val routesApiKey: String? by lazy { usableValue(AndroidDestinationPlatformSupport.ROUTES_API_KEY_META) }

    /**
     * Owner-confirmed fact: this build has checked that Google rejects Routes
     * requests carrying the wrong Android identifiers. False by default so an
     * unset/typo'd flag can only ever *disable* routing, never enable it.
     */
    val routesMobileRestrictionVerified: Boolean
        get() = readBoolean(AndroidDestinationPlatformSupport.ROUTES_MOBILE_RESTRICTION_VERIFIED_META)

    /** Package name, sent as `X-Android-Package`. */
    val androidPackage: String? get() = app.packageName.ifBlank { null }

    /**
     * SHA-1 of the signing certificate, hex without separators, sent as
     * `X-Android-Cert` (Google's documented format). Null on any install-API
     * failure — a provider call without it is refused by
     * [com.riderapp.app.feature.destination.data.RoutesApiConfig.refuseReason].
     */
    val androidCertSha1: String? by lazy { signingCertSha1() }

    private fun usableValue(metaKey: String): String? {
        val value = readString(metaKey) ?: return null
        if (value.isBlank() || value.startsWith(AndroidDestinationPlatformSupport.TEMPLATE_PREFIX)) return null
        return value
    }

    private fun readString(metaKey: String): String? = metaData()?.getString(metaKey)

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

    private fun signingCertSha1(): String? =
        try {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val info = app.packageManager.getPackageInfo(app.packageName, flags)
            val signatures = info.signingInfo?.apkContentsSigners ?: return null
            val signature = signatures.firstOrNull() ?: return null
            val digest = MessageDigest.getInstance("SHA-1").digest(signature.toByteArray())
            digest.joinToString(separator = "") { byte -> "%02X".format(byte) }
        } catch (e: Exception) {
            // Any failure here means we cannot prove which app is calling; the
            // route provider then refuses to send the key rather than sending
            // it without its Android restriction.
            null
        }
}
