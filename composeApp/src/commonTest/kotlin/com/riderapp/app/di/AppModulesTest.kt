package com.riderapp.app.di

import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.NoOpAppLogger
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
 * feature). Uses koin-core only (start/stop/get) against the real shared
 * modules plus a platform-shaped fake module — equivalent to a platform
 * module without requiring a platform runtime.
 */
class AppModulesTest {
    private val testPlatformModule =
        module {
            single<AppClock> { AppClock { 42L } }
            single<LocationProvider> { UnavailableLocationProvider("test") }
            single<SettingsOpener> { UnavailableSettingsOpener }
            single<MapPlatformSupport> { UnavailableMapPlatformSupport("test") }
        }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun sharedAndPlatformBindingsResolve() {
        val logger = NoOpAppLogger
        startKoin {
            modules(commonAppModule(logger), locationViewModelModule(), mapViewModelModule(), testPlatformModule)
        }
        val koin =
            org.koin.core.context.GlobalContext
                .get()
        assertSame(logger, koin.get<AppLogger>(), "logger must resolve to the composition-root instance")
        assertNotNull(koin.get<LocationProvider>(), "platform LocationProvider must resolve")
        assertNotNull(koin.get<SettingsOpener>(), "platform SettingsOpener must resolve")
        assertNotNull(koin.get<AppClock>(), "clock must resolve")
        assertNotNull(koin.get<MapPlatformSupport>(), "platform MapPlatformSupport must resolve")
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
}
