package com.riderapp.app.di

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthUseCases
import com.riderapp.app.feature.auth.domain.ProfileUseCases
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import com.riderapp.app.feature.auth.ui.AuthViewModel
import com.riderapp.app.feature.groups.domain.GroupUseCases
import com.riderapp.app.feature.groups.ui.CreateOrJoinViewModel
import com.riderapp.app.feature.groups.ui.GroupDetailsViewModel
import com.riderapp.app.feature.groups.ui.GroupsViewModel
import com.riderapp.app.feature.liveLocation.domain.LiveShareSession
import com.riderapp.app.feature.liveLocation.ui.LiveMapViewModel
import com.riderapp.app.feature.location.LocationViewModel
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.ride.domain.RideUseCases
import com.riderapp.app.feature.ride.ui.RideViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

// Koin composition roots (D-017). Shared definitions live in commonMain;
// each platform entry point calls one `initKoinX` function that assembles
// `commonAppModule + locationViewModelModule + mapViewModelModule +
// authModule + <platform module>`. Only one container may exist: startKoinIfAbsent guards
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

/**
 * Authentication feature bindings (brick 4). Domain contracts (AuthRepository,
 * UserProfileRepository) are implemented in platform modules. Use cases and
 * ViewModel live in commonMain.
 */
fun authModule(logger: AppLogger): Module =
    module {
        viewModelOf(::AuthViewModel)
        // Use cases are stateless; provide as singletons.
        // AuthUseCases has default validation use cases; only inject repositories + logger.
        single<AuthUseCases> { AuthUseCases(get(), get(), logger = logger) }
        single<ProfileUseCases> { ProfileUseCases(get(), logger) }
    }

/**
 * Groups/membership/invitation feature bindings (brick 5). The
 * GroupRepository/InvitationRepository contracts are implemented in platform
 * modules (Firestore on Android, explicit unavailable elsewhere); use cases
 * and ViewModels live in commonMain.
 */
fun groupsModule(logger: AppLogger): Module =
    module {
        viewModelOf(::GroupsViewModel)
        viewModelOf(::CreateOrJoinViewModel)
        viewModelOf(::GroupDetailsViewModel)
        // Use cases are stateless; provide as singletons.
        single<GroupUseCases> {
            GroupUseCases(get(), get(), get(), get(), logger = logger)
        }
    }

/**
 * Active-ride lifecycle feature bindings (brick 6). The RideRepository
 * contract is implemented in platform modules (Firestore on Android,
 * explicit unavailable elsewhere); use cases and the ViewModel live in
 * commonMain.
 */
fun ridesModule(logger: AppLogger): Module =
    module {
        viewModelOf(::RideViewModel)
        // Use cases are stateless; provide as singletons.
        single<RideUseCases> {
            RideUseCases(get(), get(), logger = logger)
        }
    }

/**
 * Live group map / real-time location sharing feature bindings (brick 7,
 * D-042). Platform modules supply `LiveLocationRepository` and
 * `LocationStreamProvider` (Firestore/fused on Android, explicit
 * unavailable elsewhere); the session orchestrator and ViewModel live in
 * commonMain. The session is stateless between runs (its Volatile stop
 * flag is reset on each [LiveShareSession.share]); provide as a singleton
 * so stop() from any caller reaches the active session.
 */
fun liveMapModule(logger: AppLogger): Module =
    module {
        viewModelOf(::LiveMapViewModel)
        single {
            LiveShareSession(
                locationProvider = get(),
                streamProvider = get(),
                repository = get(),
            )
        }
    }

/** Starts Koin exactly once per process; later calls are no-ops. */
fun startKoinIfAbsent(config: KoinAppDeclaration) {
    if (KoinPlatformTools.defaultContext().getOrNull() == null) {
        startKoin { config() }
    }
}
