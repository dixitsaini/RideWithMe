package com.riderapp.app.di

import android.app.Application
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.PrintAppLogger
import com.riderapp.app.feature.auth.data.FirebaseAuthRepository
import com.riderapp.app.feature.auth.data.FirebaseUserProfileRepository
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import com.riderapp.app.feature.groups.data.FirebaseGroupRepository
import com.riderapp.app.feature.groups.data.FirebaseInvitationRepository
import com.riderapp.app.feature.groups.data.SecureRandomSource
import com.riderapp.app.feature.groups.domain.GroupRepository
import com.riderapp.app.feature.groups.domain.InvitationRepository
import com.riderapp.app.feature.liveLocation.data.FirebaseLiveLocationRepository
import com.riderapp.app.feature.liveLocation.domain.LiveLocationRepository
import com.riderapp.app.feature.liveLocation.platform.AndroidLocationStreamProvider
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationStreamProvider
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.location.platform.AndroidLocationProvider
import com.riderapp.app.feature.location.platform.AndroidPermissionRequester
import com.riderapp.app.feature.location.platform.AndroidSettingsOpener
import com.riderapp.app.feature.map.MapPlatformSupport
import com.riderapp.app.feature.map.platform.AndroidMapPlatformSupport
import com.riderapp.app.feature.ride.data.FirebaseRideRepository
import com.riderapp.app.feature.ride.domain.RideRepository
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Android composition root (D-017). Called exactly once from
 * `androidApp`'s `RiderAppApplication.onCreate` — the single documented
 * container start for Android. The Application instance is captured directly
 * (no `koin-android` artifact needed: nothing else requires it).
 */
fun initKoinAndroid(
    app: Application,
    logger: AppLogger = PrintAppLogger(),
) {
    startKoinIfAbsent {
        modules(
            commonAppModule(logger),
            locationViewModelModule(),
            mapViewModelModule(),
            authModule(logger),
            groupsModule(logger),
            ridesModule(logger),
            liveMapModule(logger),
            androidPlatformModule(app),
        )
    }
}

internal fun androidPlatformModule(app: Application): Module =
    module {
        single<AppClock> { AppClock { System.currentTimeMillis() } }
        // Long-lived bridge; MainActivity attaches its launcher in onCreate.
        single { AndroidPermissionRequester() }
        single<SettingsOpener> { AndroidSettingsOpener(app) }
        single<LocationProvider> { AndroidLocationProvider(app, get()) }
        // Renderer availability + Maps API-key presence (D-020/D-021); value never exposed.
        single<MapPlatformSupport> { AndroidMapPlatformSupport(app) }
        // Firebase Auth + Firestore (brick 4)
        single<FirebaseAuth> { FirebaseAuth.getInstance() }
        single<FirebaseFirestore> { FirebaseFirestore.getInstance() }
        single<AuthRepository> { FirebaseAuthRepository(get(), get(), get(), get()) }
        single<UserProfileRepository> { FirebaseUserProfileRepository(get(), get(), get()) }
        // Groups + invitations (brick 5): real Firestore implementations.
        single<GroupRepository> { FirebaseGroupRepository(get(), get(), get()) }
        single<InvitationRepository> { FirebaseInvitationRepository(get(), get(), get(), SecureRandomSource()) }
        // Active ride lifecycle (brick 6): real Firestore implementation.
        single<RideRepository> { FirebaseRideRepository(get(), get(), get()) }
        // Live group map / real-time location sharing (brick 7): real
        // Firestore publish/observe + fused continuous stream (D-042).
        single<LiveLocationRepository> { FirebaseLiveLocationRepository(get(), get()) }
        single<LocationStreamProvider> { AndroidLocationStreamProvider(app) }
    }
