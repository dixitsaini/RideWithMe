package com.riderapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.riderapp.app.feature.location.platform.bindLocationPermissionBridge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Registers the Activity Result launcher with the injected location
        // permission bridge (must happen before STARTED). Requires
        // RiderAppApplication to have started the Koin container.
        bindLocationPermissionBridge()
        enableEdgeToEdge()
        setContent {
            App()
        }
    }
}
