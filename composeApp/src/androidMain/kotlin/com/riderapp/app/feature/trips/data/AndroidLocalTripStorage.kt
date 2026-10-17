package com.riderapp.app.feature.trips.data

import android.content.Context
import java.io.File

/**
 * [LocalTripStorage] backed by the app's private files directory (brick 9,
 * D-044). The file lives under `filesDir/`, which is app-private on Android:
 * it is never shared with other apps, never written to external storage, and
 * never leaves the device.
 *
 * Reads and writes are synchronous on the caller's dispatcher; the store
 * serializes mutations with a mutex and the payload is a single small JSON
 * document, so the cost is negligible.
 *
 * Privacy: the file contains raw GPS samples. Nothing in this class logs its
 * content, and the file name carries no trip data.
 */
class AndroidLocalTripStorage(
    context: Context,
) : LocalTripStorage {
    private val file = File(context.filesDir, FILE_NAME)

    override fun read(): String? =
        runCatching {
            if (!file.exists()) return null
            file.readText()
        }.getOrNull()

    override fun write(content: String): Boolean =
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(content)
            // Durability check: confirm the bytes landed before claiming success.
            file.readText() == content
        }.getOrDefault(false)

    override fun clear(): Boolean =
        runCatching {
            if (!file.exists()) return false
            file.delete()
        }.getOrDefault(false)

    companion object {
        /** Stable, content-free file name (never encodes trip data). */
        private const val FILE_NAME: String = "trips.json"
    }
}
