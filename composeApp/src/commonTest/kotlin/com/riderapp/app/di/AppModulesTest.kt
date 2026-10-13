package com.riderapp.app.di

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.feature.auth.domain.AuthRepository
import com.riderapp.app.feature.auth.domain.AuthUseCases
import com.riderapp.app.feature.auth.domain.ProfileUseCases
import com.riderapp.app.feature.auth.domain.UserProfileRepository
import com.riderapp.app.feature.auth.ui.AuthViewModel
import com.riderapp.app.feature.groups.data.UnavailableGroupRepository
import com.riderapp.app.feature.groups.data.UnavailableInvitationRepository
import com.riderapp.app.feature.groups.domain.GroupRepository
import com.riderapp.app.feature.groups.domain.GroupUseCases
import com.riderapp.app.feature.groups.domain.InvitationRepository
import com.riderapp.app.feature.groups.ui.CreateOrJoinViewModel
import com.riderapp.app.feature.groups.ui.GroupDetailsViewModel
import com.riderapp.app.feature.groups.ui.GroupsViewModel
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.LocationViewModel
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.location.UnavailableLocationProvider
import com.riderapp.app.feature.location.UnavailableSettingsOpener
import com.riderapp.app.feature.map.MapPlatformSupport
import com.riderapp.app.feature.map.MapViewModel
import com.riderapp.app.feature.map.UnavailableMapPlatformSupport
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertSame

/**
 * DI registration/resolution (brick 2 §8, extended brick 3 §10 for the map
 * feature, extended brick 4 §10 for the auth feature, extended brick 5 for groups). Uses koin-core only
 * (start/stop/get) against the real shared modules plus a platform-shaped
 * fake module — equivalent to a platform module without requiring a platform
 * runtime.
 */
class AppModulesTest {
    private val testPlatformModule =
        module {
            single<AppClock> { AppClock { 42L } }
            single<LocationProvider> { UnavailableLocationProvider("test") }
            single<SettingsOpener> { UnavailableSettingsOpener }
            single<MapPlatformSupport> { UnavailableMapPlatformSupport("test") }
            single<AuthRepository> {
                com.riderapp.app.feature.auth.data
                    .UnavailableAuthRepository("test")
            }
            single<UserProfileRepository> {
                com.riderapp.app.feature.auth.data
                    .UnavailableUserProfileRepository("test")
            }
            single<GroupRepository> { UnavailableGroupRepository("test") }
            single<InvitationRepository> { UnavailableInvitationRepository("test") }
        }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun sharedAndPlatformBindingsResolve() {
        val logger = NoOpAppLogger
        startKoin {
            modules(
                commonAppModule(logger),
                locationViewModelModule(),
                mapViewModelModule(),
                authModule(logger),
                groupsModule(logger),
                testPlatformModule,
            )
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        assertSame(logger, koin.get<AppLogger>(), "logger must resolve to the composition-root instance")
        assertNotNull(koin.get<LocationProvider>(), "platform LocationProvider must resolve")
        assertNotNull(koin.get<SettingsOpener>(), "platform SettingsOpener must resolve")
        assertNotNull(koin.get<AppClock>(), "clock must resolve")
        assertNotNull(koin.get<MapPlatformSupport>(), "platform MapPlatformSupport must resolve")
        assertNotNull(koin.get<AuthRepository>(), "platform AuthRepository must resolve")
        assertNotNull(koin.get<UserProfileRepository>(), "platform UserProfileRepository must resolve")
        assertNotNull(koin.get<GroupRepository>(), "platform GroupRepository must resolve")
        assertNotNull(koin.get<InvitationRepository>(), "platform InvitationRepository must resolve")
        assertNotNull(koin.get<GroupUseCases>(), "GroupUseCases must resolve with both repositories bound")
    }

    @Test
    fun locationViewModelResolvesWithConstructorInjection() {
        startKoin {
            modules(commonAppModule(NoOpAppLogger), locationViewModelModule(), testPlatformModule)
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        val viewModel = koin.get<LocationViewModel>()
        assertNotNull(viewModel, "LocationViewModel must be constructible from the container")
        // Second resolution is a fresh instance (factory semantics), not a shared singleton.
        val second = koin.get<LocationViewModel>()
        assertNotNull(second)
    }

    @Test
    fun mapViewModelResolvesWithConstructorInjection() {
        startKoin {
            modules(commonAppModule(NoOpAppLogger), mapViewModelModule(), testPlatformModule)
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        val viewModel = koin.get<MapViewModel>()
        assertNotNull(viewModel, "MapViewModel must be constructible from the container")
        // Factory semantics: a fresh instance per resolution (per screen entry).
        assertNotNull(koin.get<MapViewModel>())
    }

    @Test
    fun authViewModelResolvesWithConstructorInjection() {
        startKoin {
            modules(commonAppModule(NoOpAppLogger), authModule(NoOpAppLogger), testPlatformModule)
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        val viewModel = koin.get<AuthViewModel>()
        assertNotNull(viewModel, "AuthViewModel must be constructible from the container")
        val second = koin.get<AuthViewModel>()
        assertNotNull(second)
    }

    @Test
    fun groupsViewModelsResolveWithConstructorInjection() {
        startKoin {
            modules(commonAppModule(NoOpAppLogger), authModule(NoOpAppLogger), groupsModule(NoOpAppLogger), testPlatformModule)
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        assertNotNull(koin.get<GroupUseCases>(), "GroupUseCases must resolve")
        assertNotNull(koin.get<GroupsViewModel>(), "GroupsViewModel must be constructible from the container")
        assertNotNull(koin.get<CreateOrJoinViewModel>(), "CreateOrJoinViewModel must be constructible from the container")
        assertNotNull(koin.get<GroupDetailsViewModel>(), "GroupDetailsViewModel must be constructible from the container")
        // Factory semantics: a fresh instance per resolution (per screen entry).
        assertNotNull(koin.get<GroupsViewModel>())
    }

    @Test
    fun authUseCasesResolve() {
        startKoin {
            modules(commonAppModule(NoOpAppLogger), authModule(NoOpAppLogger), testPlatformModule)
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        assertNotNull(koin.get<AuthUseCases>(), "AuthUseCases must resolve")
        assertNotNull(koin.get<ProfileUseCases>(), "ProfileUseCases must resolve")
    }
}
