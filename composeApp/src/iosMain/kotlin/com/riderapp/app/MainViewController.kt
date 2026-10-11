package com.riderapp.app

import androidx.compose.ui.window.ComposeUIViewController
import com.riderapp.app.di.initKoinIos

// Factory function intentionally matches the Swift-facing name MainViewController().
// initKoinIos() runs at factory call; startKoinIfAbsent guards repeated calls
// (D-017 single container).
@Suppress("ktlint:standard:function-naming")
fun MainViewController() =
    ComposeUIViewController {
        App()
    }.also { initKoinIos() }
