package com.riderapp.app.di

import android.app.Application
import com.riderapp.app.core.common.AppClock
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.PrintAppLogger
import com.riderapp.app.feature.location.LocationProvider
import com.riderapp.app.feature.location.SettingsOpener
import com.riderapp.app.feature.location.platform.AndroidLocationProvider
import com.riderapp.app.feature.location.platform.AndroidPermissionRequester
import com.riderapp.app.feature.location.platform.AndroidSettingsOpener
import com.riderapp.app.feature.map.MapPlatformSupport
import com.riderapp.app.feature.map.platform.AndroidMapPlatformSupport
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
        modules(commonAppModule(logger), locationViewModelModule(), mapViewModelModule(), androidPlatformModule(app))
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
    }
