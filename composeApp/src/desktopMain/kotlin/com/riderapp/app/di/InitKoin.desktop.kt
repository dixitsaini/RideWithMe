package com.riderapp.app.di

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.PrintAppLogger
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.location.UnavailableLocationProvider
import com.riderapp.app.feature.location.UnavailableSettingsOpener
import com.riderapp.app.feature.map.MapPlatformSupport
import com.riderapp.app.feature.map.UnavailableMapPlatformSupport
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Desktop (JVM) composition root (D-017), called from `main()` before the
 * window opens.
 *
 * Brick 2 honesty: desktop has no location implementation (no OS permission
 * model, no fused provider). The contract resolves to
 * [UnavailableLocationProvider] so the shared card shows the explicit
 * "not implemented on this platform" state — never fake coordinates.
 *
 * Brick 3 honesty: desktop has no Google Maps renderer (Google ships no
 * desktop Maps JVM SDK), so the map surface shows the explicit setup/
 * unavailable notice — never a fabricated map (ADR-010 §7).
 */
const val DESKTOP_LOCATION_UNAVAILABLE_REASON =
    "Desktop has no location integration in this build."

const val DESKTOP_MAP_UNAVAILABLE_REASON =
    "Google Maps isn't available for the desktop target in this build."

fun initKoinDesktop(logger: AppLogger = PrintAppLogger()) {
    startKoinIfAbsent {
        modules(commonAppModule(logger), locationViewModelModule(), mapViewModelModule(), desktopPlatformModule())
    }
}

internal fun desktopPlatformModule(): Module =
    module {
        single<AppClock> { AppClock { System.currentTimeMillis() } }
        single<LocationProvider> { UnavailableLocationProvider(DESKTOP_LOCATION_UNAVAILABLE_REASON) }
        single<SettingsOpener> { UnavailableSettingsOpener }
        single<MapPlatformSupport> { UnavailableMapPlatformSupport(DESKTOP_MAP_UNAVAILABLE_REASON) }
    }
