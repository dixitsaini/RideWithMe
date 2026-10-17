package com.riderapp.app.di

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthUseCases
import com.riderapp.app.feature.auth.domain.ProfileUseCases
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import com.riderapp.app.feature.auth.ui.AuthViewModel
import com.riderapp.app.feature.destination.domain.DestinationUseCases
import com.riderapp.app.feature.destination.ui.DestinationPlannerViewModel
import com.riderapp.app.feature.groups.domain.GroupUseCases
import com.riderapp.app.feature.groups.ui.CreateOrJoinViewModel
import com.riderapp.app.feature.groups.ui.GroupDetailsViewModel
import com.riderapp.app.feature.groups.ui.GroupsViewModel
import com.riderapp.app.feature.liveLocation.domain.LiveShareSession
import com.riderapp.app.feature.liveLocation.ui.LiveMapViewModel
import com.riderapp.app.feature.location.LocationViewModel
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.navigation.domain.NavigationSession
import com.riderapp.app.feature.navigation.ui.NavigationViewModel
import com.riderapp.app.feature.ride.domain.RideUseCases
import com.riderapp.app.feature.ride.ui.RideViewModel
import com.riderapp.app.feature.trips.data.JsonTripStore
import com.riderapp.app.feature.trips.data.LocalTripStorage
import com.riderapp.app.feature.trips.domain.TripStore
import com.riderapp.app.feature.trips.domain.TripUseCases
import com.riderapp.app.feature.trips.ui.TripDetailViewModel
import com.riderapp.app.feature.trips.ui.TripHistoryViewModel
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
 * commonMain. The ViewModel also takes the shared NavigationSession so
 * ending a ride can finalize any active navigation (blueprint 04).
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
 * Active navigation + trip recording feature bindings (brick 9, D-044).
 *
 * The [NavigationSession] is a process-wide singleton so the ride screen's
 * End action and the navigation screen share one session (ending a ride
 * finalizes the trip). The [TripStore] is a local JSON file store over the
 * platform's [LocalTripStorage]; platforms without a wired file path bind
 * [com.riderapp.app.feature.trips.data.UnavailableLocalTripStorage], which
 * reports honest write failures instead of pretending a trip was saved.
 */
fun navigationModule(logger: AppLogger): Module =
    module {
        viewModelOf(::NavigationViewModel)
        single<NavigationSession> { NavigationSession(get(), get(), logger) }
    }

/**
 * Trip-history feature bindings (brick 9). Local-only: the store is the
 * device file store, never a network client.
 */
fun tripsModule(logger: AppLogger): Module =
    module {
        viewModelOf(::TripHistoryViewModel)
        viewModelOf(::TripDetailViewModel)
        single<TripStore> { JsonTripStore(get()) }
        single { TripUseCases(get(), logger) }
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

/**
 * Destination search + route preview feature bindings (brick 8). Platform
 * modules supply `DestinationPlatformSupport`, `DestinationSearchRepository`
 * and `RouteProvider` (Google Places/Routes on Android, explicit unavailable
 * elsewhere); the use cases and the planner ViewModel live in commonMain.
 */
fun destinationModule(logger: AppLogger): Module =
    module {
        viewModelOf(::DestinationPlannerViewModel)
        single {
            DestinationUseCases(
                searchRepository = get(),
                routeProvider = get(),
                logger = logger,
            )
        }
    }

/** Starts Koin exactly once per process; later calls are no-ops. */
fun startKoinIfAbsent(config: KoinAppDeclaration) {
    if (KoinPlatformTools.defaultContext().getOrNull() == null) {
        startKoin { config() }
    }
}
