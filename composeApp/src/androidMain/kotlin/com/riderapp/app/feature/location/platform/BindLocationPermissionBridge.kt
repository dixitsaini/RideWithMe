package com.riderapp.app.feature.location.platform

import androidx.activity.ComponentActivity
import org.koin.core.context.GlobalContext

/**
 * Binds this activity's permission-result launcher into the process-wide
 * [AndroidPermissionRequester]. Call from `onCreate` (Activity Result API
 * requires registration before STARTED). Lives here so `androidApp` needs no
 * Koin imports; Koin is an implementation detail of the shared module.
 *
 * Crashes loudly if the container was not started (RiderAppApplication
 * missing) — a wiring error, never a silent fake-granted permission path.
 */
fun ComponentActivity.bindLocationPermissionBridge() {
    GlobalContext.get().get<AndroidPermissionRequester>().attach(this)
}
