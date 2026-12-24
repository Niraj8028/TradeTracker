package com.wallstreet.core.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.UUID

/**
 * Keeps trade screenshots in the app's own storage. The picker only lends us its link until the
 * app restarts, so saving that link (as 1.0 did) left every screenshot broken by the next day.
 */
class ScreenshotStore(private val context: Context) {

    private val folder: File get() = File(context.filesDir, FOLDER).apply { mkdirs() }

    /** Returns a permanent path for [source], or `null` if the picture can't be read. */
    suspend fun keep(source: String?): String? = withContext(Dispatchers.IO) {
        if (source.isNullOrBlank()) return@withContext null
        if (!source.startsWith("content:")) return@withContext source
        try {
            val file = File(folder, "${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(Uri.parse(source))?.use { input ->
                file.outputStream().use { input.copyTo(it) }
            } ?: return@withContext null
            file.absolutePath
        } catch (e: Exception) {
            Timber.w(e, "Couldn't keep screenshot")
            null
        }
    }

    /** Removes a screenshot that no trade uses any more. Ignores anything outside our folder. */
    suspend fun discard(path: String?) = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext
        val file = File(path)
        if (file.parentFile == folder) file.delete()
    }

    private companion object {
        const val FOLDER = "trade_screenshots"
    }
}
