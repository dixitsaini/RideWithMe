package com.riderapp.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.riderapp.app.core.designsystem.theme.RiderAppTheme
import com.riderapp.app.core.logging.AppLogger
import com.riderapp.app.core.logging.NoOpAppLogger
import com.riderapp.app.core.navigation.RiderAppNavHost

val LocalAppLogger = staticCompositionLocalOf<AppLogger> { NoOpAppLogger }

/**
 * Root composable: theme + shell navigation. Platform entry points call this.
 */
@Composable
fun App(logger: AppLogger = NoOpAppLogger) {
    CompositionLocalProvider(LocalAppLogger provides logger) {
        RiderAppTheme {
            RiderAppNavHost()
        }
    }
}
