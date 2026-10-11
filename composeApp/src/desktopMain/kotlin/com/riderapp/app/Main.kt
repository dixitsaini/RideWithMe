package com.riderapp.app

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.riderapp.app.di.initKoinDesktop

fun main() =
    application {
        // Single Koin container for the desktop process (D-017); must start
        // before the first composition resolves dependencies.
        initKoinDesktop()
        Window(
            onCloseRequest = ::exitApplication,
            title = "Rider App (dev)",
            state = rememberWindowState(),
        ) {
            App()
        }
    }
