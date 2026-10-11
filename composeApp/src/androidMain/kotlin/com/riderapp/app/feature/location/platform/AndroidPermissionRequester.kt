package com.riderapp.app.feature.location.platform

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.riderapp.app.feature.location.PermissionStatus
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * Android bridge for the foreground permission prompt (D-018).
 *
 * Wiring contract: the activity must call [attach] in `onCreate` (the
 * Activity Result API requires registration before STARTED). The activity is
 * held via [WeakReference] — configuration changes re-attach a new instance;
 * no Activity leak. Only one request may be in flight; a second [request]
 * while one is pending resolves the pending continuation with
 * [PermissionStatus.Denied] instead of stacking prompts.
 *
 * "Requested before" is tracked in memory only: after process death the next
 * denial self-corrects to DeniedForever via the rationale check on the
 * following request. Documented limitation, no persistence in this brick.
 */
class AndroidPermissionRequester {
    private var launcher: ActivityResultLauncher<Array<String>>? = null
    private var activityRef: WeakReference<ComponentActivity>? = null
    private var pending: kotlin.coroutines.Continuation<PermissionStatus>? = null
    private var requestedBefore: Boolean = false

    /** True once a system prompt has been shown this process (for status mapping). */
    fun hasRequestedBefore(): Boolean = requestedBefore

    fun attach(activity: ComponentActivity) {
        activityRef = WeakReference(activity)
        launcher =
            activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
                val activity = activityRef?.get()
                val status =
                    AndroidLocationMappers.mapPermissionResult(
                        fineGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true,
                        coarseGranted = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true,
                        shouldShowRationale =
                            activity
                                ?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) == true ||
                                activity
                                    ?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) == true,
                        requestedBefore = requestedBefore,
                    )
                requestedBefore = true
                pending?.resume(status)
                pending = null
            }
    }

    /**
     * Launches the system foreground-location prompt and suspends until the
     * user answers. Returns [PermissionStatus.Denied] when no launcher is
     * attached (wiring error surfaced honestly — never a fake grant).
     */
    suspend fun request(): PermissionStatus {
        val current = launcher ?: return PermissionStatus.Denied
        // A pending prompt cannot be re-shown; resolve it honestly first.
        pending?.resume(PermissionStatus.Denied)
        pending = null
        return suspendCancellableCoroutine { continuation ->
            pending = continuation
            current.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }
}
