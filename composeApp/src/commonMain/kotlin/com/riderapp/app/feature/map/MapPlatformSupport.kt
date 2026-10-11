package com.riderapp.app.feature.map

/**
 * Platform-side facts about the map renderer (brick 3, D-020): whether this
 * build ships a real renderer, whether provider configuration (API key) is
 * present, and what the provider supports. Bound once per platform in the
 * Koin composition roots; read at startup only — never per frame, never a
 * location access.
 *
 * [isConfigurationPresent] is a presence check only. Implementations must not
 * expose, log, or persist the key value itself (D-021).
 */
interface MapPlatformSupport {
    val capabilities: MapCapabilities

    /** True when this platform build has a real Google Maps renderer implementation. */
    val isRendererAvailable: Boolean

    /** True when the built app carries usable provider configuration (API key). */
    val isConfigurationPresent: Boolean

    /** Why the renderer is unavailable; null when it is available. */
    val unavailableReason: String?
}

/**
 * Honest "no map renderer on this platform yet" binding (desktop, iOS until
 * the native bridge lands — ADR-010). Never fakes a map or a configured key.
 */
class UnavailableMapPlatformSupport(
    private val reason: String,
    providerName: String = "Google Maps",
) : MapPlatformSupport {
    override val capabilities =
        MapCapabilities(
            providerName = providerName,
            supportsTilt = false,
            supportsRotation = false,
            supportsDarkStyle = false,
        )

    override val isRendererAvailable: Boolean = false

    override val isConfigurationPresent: Boolean = false

    override val unavailableReason: String = reason
}
