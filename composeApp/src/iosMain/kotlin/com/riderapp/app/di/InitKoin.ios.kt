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
 *
 * Brick 4 honesty: Firebase Auth/Firestore iOS SDKs are NOT integrated yet.
 * The auth/profile contracts resolve to unavailable implementations.
 */
const val IOS_LOCATION_UNAVAILABLE_REASON =
    "Core Location integration is planned; see ADR-004 for the iOS implementation plan."

const val IOS_MAP_UNAVAILABLE_REASON =
    "Google Maps iOS SDK integration is pending an Xcode setup; see ADR-010."

const val IOS_AUTH_UNAVAILABLE_REASON =
    "Firebase Auth integration is pending an iOS setup; see ADR-XXX."

const val IOS_PROFILE_UNAVAILABLE_REASON =
    "Firestore profile integration is pending an iOS setup; see ADR-XXX."

const val IOS_GROUPS_UNAVAILABLE_REASON =
    "Groups require the Firebase iOS SDK; see ADR-012 for the iOS follow-up."

const val IOS_INVITATIONS_UNAVAILABLE_REASON =
    "Invitations require the Firebase iOS SDK; see ADR-012 for the iOS follow-up."

const val IOS_RIDES_UNAVAILABLE_REASON =
    "Rides require the Firebase iOS SDK; see ADR-013 for the iOS follow-up."

const val IOS_LIVE_LOCATION_UNAVAILABLE_REASON =
    "Live location sharing requires the Firebase iOS SDK and Core Location; see ADR-013."

fun initKoinIos(logger: AppLogger = PrintAppLogger()) {
    startKoinIfAbsent {
        modules(
            commonAppModule(logger),
            locationViewModelModule(),
            mapViewModelModule(),
            authModule(logger),
            groupsModule(logger),
            ridesModule(logger),
            liveMapModule(logger),
            iosPlatformModule(),
        )
    }
}

internal fun iosPlatformModule(): Module =
    module {
        single<AppClock> { AppClock { (NSDate().timeIntervalSince1970 * 1000).toLong() } }
        single<LocationProvider> { UnavailableLocationProvider(IOS_LOCATION_UNAVAILABLE_REASON) }
        single<SettingsOpener> { UnavailableSettingsOpener }
        single<MapPlatformSupport> { UnavailableMapPlatformSupport(IOS_MAP_UNAVAILABLE_REASON) }
        // Auth unavailable (brick 4)
        single<AuthRepository> { UnavailableAuthRepository(IOS_AUTH_UNAVAILABLE_REASON) }
        single<UserProfileRepository> { UnavailableUserProfileRepository(IOS_PROFILE_UNAVAILABLE_REASON) }
        // Groups unavailable (brick 5)
        single<GroupRepository> { UnavailableGroupRepository(IOS_GROUPS_UNAVAILABLE_REASON) }
        single<InvitationRepository> { UnavailableInvitationRepository(IOS_INVITATIONS_UNAVAILABLE_REASON) }
        // Rides unavailable (brick 6)
        single<RideRepository> { UnavailableRideRepository(IOS_RIDES_UNAVAILABLE_REASON) }
        // Live location unavailable (brick 7)
        single<LiveLocationRepository> { UnavailableLiveLocationRepository(IOS_LIVE_LOCATION_UNAVAILABLE_REASON) }
        single<LocationStreamProvider> { UnavailableLocationStreamProvider(IOS_LIVE_LOCATION_UNAVAILABLE_REASON) }
    }
