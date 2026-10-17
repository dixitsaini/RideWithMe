package com.riderapp.app.feature.trips.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/**
 * Android share-sheet handoff (brick 10, decision 1/D-045): local export
 * through the system share sheet, nothing else — no upload, no backend, no
 * Firestore.
 *
 * Mechanics per format:
 * - Summary (text/plain): ACTION_SEND with EXTRA_TEXT — no file written.
 * - GPX (application/gpx+xml): body written to the app-private
 *   `cacheDir/exports/` directory and handed over through a
 *   [FileProvider] URI (declared in the shared module manifest; authority
 *   is a fixed, package-unique constant). The chooser grant is explicit so
 *   the receiving app can read the file once.
 *
 * Honesty: only a chooser that actually launched is [TripShareOutcome
 * .Opened]; a failed launch resolves to [TripShareOutcome.Unavailable]
 * (never a fabricated success). Launching from the Application context
 * requires FLAG_ACTIVITY_NEW_TASK.
 */
class AndroidTripShareHandoff(
    private val context: Context,
) : TripShareHandoff {
    override suspend fun share(content: TripExportContent): TripShareOutcome {
        val spec = AndroidTripShareSpecs.of(content)
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = spec.mimeType
                if (spec.usesTextExtras) {
                    putExtra(Intent.EXTRA_TEXT, content.body)
                } else {
                    // Write once; reuse the same URI for the stream and the
                    // ClipData copy-grant for older choice receivers.
                    val uri = exportUri(content)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                putExtra(Intent.EXTRA_SUBJECT, spec.subject)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        return launchChooser(intent)
    }

    private fun launchChooser(intent: Intent): TripShareOutcome =
        try {
            context.startActivity(Intent.createChooser(intent, null))
            TripShareOutcome.Opened
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            // No receiving app / chooser failure: an honest platform gap —
            // class name only, never the payload (D-015/D-019).
            TripShareOutcome.Unavailable(TRIP_SHARE_UNAVAILABLE_MESSAGE)
        }

    /**
     * Writes the GPX body into the exports cache directory and resolves a
     * shareable provider URI. Cache space is system-managed; the export is
     * cleaned up by the project's clearCache on next boot.
     */
    private fun exportUri(content: TripExportContent): Uri {
        val file = File(File(context.cacheDir, EXPORT_DIR), content.fileName)
        file.parentFile?.mkdirs()
        file.writeText(content.body)
        return FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)
    }

    companion object {
        /** Must match the provider authority declared in the shared manifest. */
        const val FILE_PROVIDER_AUTHORITY: String = "com.riderapp.app.shared.trips.fileprovider"

        /** Cache sub-directory that mirrors the FileProvider cache-path. */
        internal const val EXPORT_DIR: String = "exports"

        /** Static, payload-free reason surfaced when no share receiver exists. */
        internal const val TRIP_SHARE_UNAVAILABLE_MESSAGE: String =
            "No app on this device accepted the share request. Try again after installing one that can receive it."
    }
}
