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
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

/**
 * iOS composition root (D-017). Called from `MainViewController()` (guarded
 * by `startKoinIfAbsent` because the factory may run more than once).
 *
 * Brick 2 honesty: the iOS Core Location adapter is NOT implemented yet
 * (Windows environment cannot compile/validate iOS). The location contract
 * resolves to [UnavailableLocationProvider] with an explicit reason, so the
 * shared UI shows the documented "not implemented on this platform" state
 * instead of fake coordinates or a fake permission grant. See ADR-004 for
 * the Core Location integration plan.
 *
 * Brick 3 honesty: the native Google Maps iOS SDK bridge is NOT implemented
 * yet either (needs Xcode + SPM wiring; ADR-010 §5) — the map contract
 * resolves to [UnavailableMapPlatformSupport] with an explicit reason.
 */
const val IOS_LOCATION_UNAVAILABLE_REASON =
    "Core Location integration is planned; see ADR-004 for the iOS implementation plan."

const val IOS_MAP_UNAVAILABLE_REASON =
    "Google Maps iOS SDK integration is pending an Xcode setup; see ADR-010."

fun initKoinIos(logger: AppLogger = PrintAppLogger()) {
    startKoinIfAbsent {
        modules(commonAppModule(logger), locationViewModelModule(), mapViewModelModule(), iosPlatformModule())
    }
}

internal fun iosPlatformModule(): Module =
    module {
        single<AppClock> { AppClock { (NSDate().timeIntervalSince1970 * 1000).toLong() } }
        single<LocationProvider> { UnavailableLocationProvider(IOS_LOCATION_UNAVAILABLE_REASON) }
        single<SettingsOpener> { UnavailableSettingsOpener }
        single<MapPlatformSupport> { UnavailableMapPlatformSupport(IOS_MAP_UNAVAILABLE_REASON) }
    }
