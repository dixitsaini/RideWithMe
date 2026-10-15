package com.riderapp.app.di

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.PrintAppLogger
import com.riderapp.app.feature.auth.data.UnavailableAuthRepository
import com.riderapp.app.feature.auth.data.UnavailableUserProfileRepository
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import com.riderapp.app.feature.groups.data.UnavailableGroupRepository
import com.riderapp.app.feature.groups.data.UnavailableInvitationRepository
import com.riderapp.app.feature.groups.domain.GroupRepository
import com.riderapp.app.feature.groups.domain.InvitationRepository
import com.riderapp.app.feature.liveLocation.data.UnavailableLiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.LiveLocationRepository
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.location.UnavailableLocationProvider
import com.riderapp.app.feature.location.UnavailableLocationStreamProvider
import com.riderapp.app.feature.location.UnavailableSettingsOpener
import com.riderapp.app.feature.map.MapPlatformSupport
import com.riderapp.app.feature.map.UnavailableMapPlatformSupport
import com.riderapp.app.feature.ride.data.UnavailableRideRepository
import com.riderapp.app.feature.ride.domain.RideRepository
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
 *
 * Brick 4 honesty: Firebase Auth/Firestore are not available for desktop.
 * The auth/profile contracts resolve to unavailable implementations.
 *
 * Brick 5 honesty: groups/invitations have no desktop implementation in this
 * build; both contracts resolve to explicit unavailable implementations.
 *
 * Brick 6 honesty: the active-ride lifecycle has no desktop implementation
 * in this build; the contract resolves to an explicit unavailable
 * implementation — never a fake ride.
 *
 * Brick 7 honesty: live location sharing has no desktop implementation in
 * this build; both contracts resolve to explicit unavailable
 * implementations — never a fake pin.
 */
const val DESKTOP_LOCATION_UNAVAILABLE_REASON =
    "Desktop has no location integration in this build."

const val DESKTOP_MAP_UNAVAILABLE_REASON =
    "Google Maps isn't available for the desktop target in this build."

const val DESKTOP_AUTH_UNAVAILABLE_REASON =
    "Firebase Auth is not available for the desktop target in this build."

const val DESKTOP_PROFILE_UNAVAILABLE_REASON =
    "Firestore profile is not available for the desktop target in this build."

const val DESKTOP_GROUPS_UNAVAILABLE_REASON =
    "Groups are not available for the desktop target in this build."

const val DESKTOP_INVITATIONS_UNAVAILABLE_REASON =
    "Invitations are not available for the desktop target in this build."

const val DESKTOP_RIDES_UNAVAILABLE_REASON =
    "Rides are not available for the desktop target in this build."

const val DESKTOP_LIVE_LOCATION_UNAVAILABLE_REASON =
    "Live location sharing is not available for the desktop target in this build."

fun initKoinDesktop(logger: AppLogger = PrintAppLogger()) {
    startKoinIfAbsent {
        modules(
            commonAppModule(logger),
            locationViewModelModule(),
            mapViewModelModule(),
            authModule(logger),
            groupsModule(logger),
            ridesModule(logger),
            liveMapModule(logger),
            desktopPlatformModule(),
        )
    }
}

internal fun desktopPlatformModule(): Module =
    module {
        single<AppClock> { AppClock { System.currentTimeMillis() } }
        single<LocationProvider> { UnavailableLocationProvider(DESKTOP_LOCATION_UNAVAILABLE_REASON) }
        single<SettingsOpener> { UnavailableSettingsOpener }
        single<MapPlatformSupport> { UnavailableMapPlatformSupport(DESKTOP_MAP_UNAVAILABLE_REASON) }
        // Auth unavailable (brick 4)
        single<AuthRepository> { UnavailableAuthRepository(DESKTOP_AUTH_UNAVAILABLE_REASON) }
        single<UserProfileRepository> { UnavailableUserProfileRepository(DESKTOP_PROFILE_UNAVAILABLE_REASON) }
        // Groups unavailable (brick 5)
        single<GroupRepository> { UnavailableGroupRepository(DESKTOP_GROUPS_UNAVAILABLE_REASON) }
        single<InvitationRepository> { UnavailableInvitationRepository(DESKTOP_INVITATIONS_UNAVAILABLE_REASON) }
        // Rides unavailable (brick 6)
        single<RideRepository> { UnavailableRideRepository(DESKTOP_RIDES_UNAVAILABLE_REASON) }
        // Live location unavailable (brick 7)
        single<LiveLocationRepository> { UnavailableLiveLocationRepository(DESKTOP_LIVE_LOCATION_UNAVAILABLE_REASON) }
        single<LocationStreamProvider> { UnavailableLocationStreamProvider(DESKTOP_LIVE_LOCATION_UNAVAILABLE_REASON) }
    }
