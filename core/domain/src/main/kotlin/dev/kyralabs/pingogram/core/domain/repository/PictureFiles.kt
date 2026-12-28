package dev.kyralabs.pingogram.core.domain.repository

/**
 * Tells whether a file on the device is a picture Android decodes, from the file's header alone and off the main
 * thread: what decides, for a picture sent as a file that came without a thumbnail, whether the app shows it itself.
 */
fun interface PictureFiles {
    /** Whether the file at [path] reads as a picture; false for a damaged or missing file and for any other content. */
    suspend fun isPicture(path: String): Boolean
}
