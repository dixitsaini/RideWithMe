package com.riderapp.app.feature.destination

/**
 * Honest capability/configuration facts for the destination feature, mirroring
 * [com.riderapp.app.feature.map.MapPlatformSupport].
 *
 * Split on purpose:
 * - `is*Supported` — does this platform build ship an implementation at all
 *   (Android yes; desktop/iOS no, until their providers land).
 * - `is*Configured` — is the required credential present in this build.
 *
 * The values themselves are never exposed: implementations report presence
 * only, exactly like the Maps key check (D-021). UI reads these facts to show
 * an explicit setup/unavailable state instead of a broken flow.
 */
interface DestinationPlatformSupport {
    val isSearchSupported: Boolean

    val isSearchConfigured: Boolean

    val searchUnavailableReason: String?

    val isRouteSupported: Boolean

    val isRouteConfigured: Boolean

    val routeUnavailableReason: String?
}

/**
 * Explicit "no destination search or routing on this platform yet" binding for
 * desktop and iOS. Never fakes a provider, never reports configured.
 */
class UnavailableDestinationPlatformSupport(
    reason: String,
) : DestinationPlatformSupport {
    override val isSearchSupported: Boolean = false

    override val isSearchConfigured: Boolean = false

    override val searchUnavailableReason: String? = reason

    override val isRouteSupported: Boolean = false

    override val isRouteConfigured: Boolean = false

    override val routeUnavailableReason: String? = reason
}
