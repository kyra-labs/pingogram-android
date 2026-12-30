package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * Whether a downloaded file is the update it should be (`docs/adr/0056-in-app-updater.md`): the size and SHA-256 that
 * the release names, and an app that Android can install over this one, which [installed] and [archive] read. Android
 * checks the certificate again; here a wrong file is noticed before the user is asked to install it.
 */
internal class UpdateVerifier(
    private val installed: () -> ApkIdentity?,
    private val archive: (File) -> ApkIdentity?,
) {
    constructor(reader: ApkReader) : this(reader::installed, reader::archive)

    /** Reads the whole [file], so only on `io`. */
    fun isGenuine(
        file: File,
        update: AppUpdate,
    ): Boolean =
        file.length() == update.file.size && file.sha256() == update.file.sha256 && replacesInstalled(archive(file))

    private fun replacesInstalled(update: ApkIdentity?): Boolean {
        val current = installed()
        return update != null &&
            current != null &&
            update.packageName == current.packageName &&
            update.versionCode > current.versionCode &&
            update.certificates == current.certificates
    }
}

private fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(inputStream(), digest).use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        do {
            val count = input.read(buffer)
        } while (count >= 0)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
