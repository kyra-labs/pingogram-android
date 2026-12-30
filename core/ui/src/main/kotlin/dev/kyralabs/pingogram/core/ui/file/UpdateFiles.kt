package dev.kyralabs.pingogram.core.ui.file

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

// The downloaded update of the in-app updater, handed to Android's own installer on phones that refuse the updater's
// install session (docs/adr/0056-in-app-updater.md), through the app's FileProvider like TDLib's files (TdlibFiles.kt).

/** The directory under `noBackupFilesDir` of the update; keep in sync with `file_paths.xml` and `core:data`. */
private const val UPDATE_DIRECTORY = "update"

private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

/**
 * Opens the downloaded update at [path] in Android's own installer, with a read grant for its URI, as an APK from a
 * chat is opened. Works from any context: the installer gets a task of its own.
 */
fun Context.viewUpdateFile(path: String): ExternalFileResult {
    val uri = updateFileUri(path) ?: return ExternalFileResult.Unavailable
    val view =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        startActivity(view)
        ExternalFileResult.Started
    } catch (_: ActivityNotFoundException) {
        ExternalFileResult.NoApp
    }
}

/** A URI for the file at [path]; null unless it is one of the update's folder, with `..` and links resolved. */
private fun Context.updateFileUri(path: String): Uri? =
    try {
        File(path)
            .canonicalFile
            .takeIf { it.isFile && it.parentFile == File(noBackupFilesDir, UPDATE_DIRECTORY).canonicalFile }
            ?.let { FileProvider.getUriForFile(this, tdlibFilesAuthority(), it) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        // file_paths.xml does not serve the folder.
        null
    }
