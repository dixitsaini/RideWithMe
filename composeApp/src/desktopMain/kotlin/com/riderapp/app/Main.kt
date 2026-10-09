package com.riderapp.app

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() =
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Rider App (dev)",
            state = rememberWindowState(),
        ) {
            App()
        }
    }
