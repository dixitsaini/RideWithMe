package com.riderapp.app.di

import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.location.LocationViewModel
import com.riderapp.app.feature.map.MapViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

// Koin composition roots (D-017). Shared definitions live in commonMain;
// each platform entry point calls one `initKoinX` function that assembles
// `commonAppModule + locationViewModelModule + mapViewModelModule +
// <platform module>`. Only one container may exist: startKoinIfAbsent guards
// platforms whose entry point can run more than once (e.g. iOS
// view-controller factory).

/** Cross-platform bindings: the privacy-safe logger. */
fun commonAppModule(logger: AppLogger): Module =
    module {
        single<AppLogger> { logger }
    }

/** Shared presentation bindings. Platform modules supply LocationProvider/SettingsOpener/AppClock. */
fun locationViewModelModule(): Module =
    module {
        viewModelOf(::LocationViewModel)
    }

/**
 * Shared map-feature presentation bindings (brick 3, D-017/D-020). Platform
 * modules supply `MapPlatformSupport` (renderer availability + API-key
 * presence) alongside the existing location bindings — the map reuses the
 * Brick 2 LocationProvider, never a second implementation.
 */
fun mapViewModelModule(): Module =
    module {
        viewModelOf(::MapViewModel)
    }

/** Starts Koin exactly once per process; later calls are no-ops. */
fun startKoinIfAbsent(config: KoinAppDeclaration) {
    if (KoinPlatformTools.defaultContext().getOrNull() == null) {
        startKoin { config() }
    }
}
