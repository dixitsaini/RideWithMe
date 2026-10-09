package com.riderapp.app

import androidx.compose.ui.window.ComposeUIViewController

// Factory function intentionally matches the Swift-facing name MainViewController().
@Suppress("ktlint:standard:function-naming")
fun MainViewController() = ComposeUIViewController { App() }
