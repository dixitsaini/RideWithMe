package com.riderapp.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.riderapp.app.core.designsystem.theme.RiderAppTheme
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.core.navigation.RiderAppNavHost
import org.koin.compose.koinInject

val LocalAppLogger = staticCompositionLocalOf<AppLogger> { NoOpAppLogger }

/**
 * Root composable: theme + shell navigation. Platform entry points start
 * Koin (di/InitKoin.*) before calling this, so the logger and feature
 * dependencies resolve from the single container (D-017). No competing
 * containers are created here.
 */
@Composable
fun App() {
    val logger = koinInject<AppLogger>()
    CompositionLocalProvider(LocalAppLogger provides logger) {
        RiderAppTheme {
            RiderAppNavHost()
        }
    }
}
