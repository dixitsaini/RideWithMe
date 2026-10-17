package com.riderapp.app.di

import android.app.Application
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.PrintAppLogger
import com.riderapp.app.feature.auth.data.FirebaseAuthRepository
import com.riderapp.app.feature.auth.data.FirebaseUserProfileRepository
import com.riderapp.app.feature.auth.data.UnavailableAuthRepository
import com.riderapp.app.feature.auth.data.UnavailableUserProfileRepository
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import com.riderapp.app.feature.destination.DestinationPlatformSupport
import com.riderapp.app.feature.destination.data.GooglePlacesDestinationSearch
import com.riderapp.app.feature.destination.data.GoogleRoutesRouteProvider
import com.riderapp.app.feature.destination.data.HttpUrlConnectionRoutesTransport
import com.riderapp.app.feature.destination.data.RoutesApiConfig
import com.riderapp.app.feature.destination.data.UnavailableDestinationSearchRepository
import com.riderapp.app.feature.destination.domain.DestinationSearchRepository
import com.riderapp.app.feature.destination.domain.RouteProvider
import com.riderapp.app.feature.destination.platform.AndroidDestinationCredentials
import com.riderapp.app.feature.destination.platform.AndroidDestinationPlatformSupport
import com.riderapp.app.feature.destination.platform.AndroidPlacesGateway
import com.riderapp.app.feature.groups.data.FirebaseGroupRepository
import com.riderapp.app.feature.groups.data.FirebaseInvitationRepository
import com.riderapp.app.feature.groups.data.SecureRandomSource
import com.riderapp.app.feature.groups.data.UnavailableGroupRepository
import com.riderapp.app.feature.groups.data.UnavailableInvitationRepository
import com.riderapp.app.feature.groups.domain.GroupRepository
import com.riderapp.app.feature.groups.domain.InvitationRepository
import com.riderapp.app.feature.liveLocation.data.FirebaseLiveLocationRepository
import com.riderapp.app.feature.liveLocation.data.UnavailableLiveLocationRepository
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
import com.riderapp.app.feature.ride.data.UnavailableRideRepository
import com.riderapp.app.feature.ride.domain.RideRepository
import com.riderapp.app.feature.trips.data.AndroidLocalTripStorage
import com.riderapp.app.feature.trips.data.LocalTripStorage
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
            destinationModule(logger),
            navigationModule(logger),
            tripsModule(logger),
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
        // Firebase Auth + Firestore singletons resolve only on the configured
        // path below: on a build without Firebase configuration,
        // `FirebaseAuth.getInstance()` throws (FirebaseInitProvider logs
        // "initialization unsuccessful") and any Koin chain reaching it would
        // crash the app — brick 11 emulator finding, reproduced on Groups.
        single<FirebaseAuth> { FirebaseAuth.getInstance() }
        single<FirebaseFirestore> { FirebaseFirestore.getInstance() }
        val firebaseConfigured = firebaseConfigured(app)
        // Firebase-backed session contracts (bricks 4-7) bind the shared
        // honest unavailable implementations when the process has no
        // FirebaseApp, so their screens surface explicit setup states
        // (mirroring the iOS/desktop composition roots) instead of crashing.
        single<AuthRepository> {
            firebaseDependent(
                configured = firebaseConfigured,
                reason = FIREBASE_AUTH_UNAVAILABLE_REASON,
                unavailable = ::UnavailableAuthRepository,
            ) { FirebaseAuthRepository(get(), get(), get(), get()) }
        }
        single<UserProfileRepository> {
            firebaseDependent(
                configured = firebaseConfigured,
                reason = FIREBASE_PROFILE_UNAVAILABLE_REASON,
                unavailable = ::UnavailableUserProfileRepository,
            ) { FirebaseUserProfileRepository(get(), get(), get()) }
        }
        // Groups + invitations (brick 5): real Firestore implementations.
        single<GroupRepository> {
            firebaseDependent(
                configured = firebaseConfigured,
                reason = FIREBASE_GROUPS_UNAVAILABLE_REASON,
                unavailable = ::UnavailableGroupRepository,
            ) { FirebaseGroupRepository(get(), get(), get()) }
        }
        single<InvitationRepository> {
            firebaseDependent(
                configured = firebaseConfigured,
                reason = FIREBASE_INVITATIONS_UNAVAILABLE_REASON,
                unavailable = ::UnavailableInvitationRepository,
            ) { FirebaseInvitationRepository(get(), get(), get(), SecureRandomSource()) }
        }
        // Active ride lifecycle (brick 6): real Firestore implementation.
        single<RideRepository> {
            firebaseDependent(
                configured = firebaseConfigured,
                reason = FIREBASE_RIDES_UNAVAILABLE_REASON,
                unavailable = ::UnavailableRideRepository,
            ) { FirebaseRideRepository(get(), get(), get()) }
        }
        // Live group map / real-time location sharing (brick 7): real
        // Firestore publish/observe + fused continuous stream (D-042).
        single<LiveLocationRepository> {
            firebaseDependent(
                configured = firebaseConfigured,
                reason = FIREBASE_LIVE_UNAVAILABLE_REASON,
                unavailable = ::UnavailableLiveLocationRepository,
            ) { FirebaseLiveLocationRepository(get(), get()) }
        }
        single<LocationStreamProvider> { AndroidLocationStreamProvider(app) }
        // Destination search + route preview (brick 8, D-043). The platform
        // support object answers "is it set up?" without exposing anything; the
        // credentials object hands the real key/package/certificate to the
        // provider adapters, which refuse to call out until the owner has
        // verified Google rejects the wrong Android identifiers.
        single<DestinationPlatformSupport> { AndroidDestinationPlatformSupport(app) }
        single { AndroidDestinationCredentials(app) }
        single<DestinationSearchRepository> {
            val credentials = get<AndroidDestinationCredentials>()
            destinationSearchRepository(credentials.placesApiKey) {
                GooglePlacesDestinationSearch(AndroidPlacesGateway(placesClient(app, credentials)))
            }
        }
        single<RouteProvider> {
            GoogleRoutesRouteProvider(
                config =
                    RoutesApiConfig(
                        apiKey = get<AndroidDestinationCredentials>().routesApiKey,
                        androidRestrictionVerified = get<AndroidDestinationCredentials>().routesMobileRestrictionVerified,
                        androidPackage = get<AndroidDestinationCredentials>().androidPackage,
                        androidCertSha1 = get<AndroidDestinationCredentials>().androidCertSha1,
                    ),
                transport = HttpUrlConnectionRoutesTransport(),
            )
        }
        // Brick 9 (D-044): local-only trip storage. Never a network client.
        single<LocalTripStorage> { AndroidLocalTripStorage(app) }
    }

/**
 * Creates the Places client used by the destination-search gateway. The SDK
 * must be initialised exactly once, with a real key; a missing/template key is
 * reported by [AndroidDestinationPlatformSupport] as an explicit setup state
 * instead of a broken search, so initialisation is only attempted when a usable
 * key exists. The key value itself is never logged (D-021).
 *
 * `initializeWithNewPlacesApiEnabled` is the 6.x entry point (the older
 * `initialize` was removed); it enables the current Places API surface this
 * gateway calls.
 */
internal fun placesClient(
    app: Application,
    credentials: AndroidDestinationCredentials,
): PlacesClient {
    val apiKey = credentials.placesApiKey
    if (!Places.isInitialized() && !apiKey.isNullOrBlank()) {
        Places.initializeWithNewPlacesApiEnabled(app, apiKey)
    }
    return Places.createClient(app)
}

/**
 * Static, payload-free reason for a keyless search (brick 11 hardening, the
 * same wording as [AndroidDestinationPlatformSupport.searchUnavailableReason]
 * so the setup state and the failure reason agree).
 */
internal const val PLACES_SEARCH_UNAVAILABLE_REASON: String =
    "Destination search isn't set up in this build. Add a Places API key (PLACES_API_KEY) to secrets.properties — see secrets.properties.example."

/**
 * Brick 11 hardening (demonstrated defect): on a keyless build the old binding
 * called `Places.createClient()` unconditionally, and the Places SDK throws
 * when the client is created from an SDK that was never initialized (no key) —
 * the app crashed at first Home render through the Koin singleton chain
 * (reproduced on the emulator: `InstanceCreationException …
 * DestinationSearchRepository` → `AndroidRuntime` FATAL, process died).
 *
 * The decision is pure and regression-tested: a blank/missing key binds the
 * same honest unavailable repository the desktop/iOS targets use, so the
 * search UI shows its explicit setup state (D-043's fail-closed posture)
 * instead of crashing; a build WITH a usable key is constructed exactly as
 * before (the gateway lambda is only invoked in that branch).
 */
internal fun destinationSearchRepository(
    placesApiKey: String?,
    configuredGateway: () -> DestinationSearchRepository,
): DestinationSearchRepository =
    when {
        placesApiKey.isNullOrBlank() -> UnavailableDestinationSearchRepository(PLACES_SEARCH_UNAVAILABLE_REASON)
        else -> configuredGateway()
    }

/** Payload-free setup reasons for a build without Firebase configuration. */
internal const val FIREBASE_SETUP_HINT: String =
    "Add androidApp/google-services.json (Firebase) and rebuild. See docs/blueprint/03-firebase.md for the owner setup steps."

internal const val FIREBASE_AUTH_UNAVAILABLE_REASON =
    "Sign-in isn't set up in this build. $FIREBASE_SETUP_HINT"

internal const val FIREBASE_PROFILE_UNAVAILABLE_REASON =
    "User profiles aren't set up in this build. $FIREBASE_SETUP_HINT"

internal const val FIREBASE_GROUPS_UNAVAILABLE_REASON =
    "Groups aren't set up in this build. $FIREBASE_SETUP_HINT"

internal const val FIREBASE_INVITATIONS_UNAVAILABLE_REASON =
    "Invitations aren't set up in this build. $FIREBASE_SETUP_HINT"

internal const val FIREBASE_RIDES_UNAVAILABLE_REASON =
    "Rides aren't set up in this build. $FIREBASE_SETUP_HINT"

internal const val FIREBASE_LIVE_UNAVAILABLE_REASON =
    "Live location sharing isn't set up in this build. $FIREBASE_SETUP_HINT"

/**
 * Reads configuration facts only: was this process started with a Firebase
 * default app (the `google-services.json` gradle setup). The repo owner's
 * Firebase project identifiers are never read here (D-021).
 */
internal fun firebaseConfigured(app: Application): Boolean = FirebaseApp.getApps(app).isNotEmpty()

/**
 * Brick 11 hardening (demonstrated defect): without `google-services.json`,
 * `FirebaseApp.initializeApp` fails at process start and
 * `FirebaseAuth.getInstance()` throws `IllegalStateException` — reproduced on
 * the emulator: tapping Groups crashed the app with an
 * `InstanceCreationException` chain (GroupsViewModel → GroupUseCases →
 * AuthRepository → FirebaseAuth). The decision mirrors
 * [destinationSearchRepository]: a configured process builds the real
 * implementation exactly as before; a keyless process binds the same honest
 * unavailable repositories the iOS/desktop targets use.
 */
internal fun <T : Any> firebaseDependent(
    configured: Boolean,
    reason: String,
    unavailable: (String) -> T,
    configuredGateway: () -> T,
): T =
    when {
        configured -> configuredGateway()
        else -> unavailable(reason)
    }
