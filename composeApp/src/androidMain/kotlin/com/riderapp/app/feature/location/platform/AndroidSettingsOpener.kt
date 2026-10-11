package com.riderapp.app.feature.location.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.riderapp.app.feature.location.SettingsOpener

/**
 * Real Android Settings recovery paths (brick 2 §4): permission recovery
 * opens the app's system page; services recovery opens location settings.
 * Returns false when the device cannot open the page — callers never pretend
 * the jump succeeded.
 */
class AndroidSettingsOpener(
    private val context: Context,
) : SettingsOpener {
    override fun openAppSettings(): Boolean =
        start(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )

    override fun openLocationSettings(): Boolean =
        start(
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )

    private fun start(intent: Intent): Boolean =
        try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
}
