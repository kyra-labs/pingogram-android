package dev.kyralabs.pingogram.core.data.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdate
import java.io.File

/**
 * The updater's folder, `noBackupFilesDir/update`: the file of one version at a time, under the release's name once it
 * is whole and checked, and until then its part, next to the tag GitHub gave the file it is a part of.
 */
internal class UpdateFiles(
    val folder: File,
) {
    /** The checked file of [update]; it exists only once it may be installed. */
    fun checked(update: AppUpdate): File = File(folder, update.file.name)

    /** What is there of [update] so far. */
    fun part(update: AppUpdate): File = File(folder, update.file.name + PART)

    /** Which file of GitHub's the part belongs to, so a changed one is not glued to it. */
    fun tag(update: AppUpdate): File = File(folder, update.file.name + TAG)

    /** How many bytes of [update] are there, all of them once it is checked. */
    fun bytes(update: AppUpdate): Long = if (checked(update).exists()) update.file.size else part(update).length()

    /** Deletes every file that is not of [update], or all of them. */
    fun keepOnly(update: AppUpdate?) {
        val kept = update?.let { setOf(checked(it), part(it), tag(it)) }.orEmpty()
        folder
            .listFiles()
            .orEmpty()
            .filterNot { it in kept }
            .forEach(File::delete)
    }

    companion object {
        /** In `noBackupFilesDir`: Android's backup must not carry an APK to another phone. */
        const val FOLDER = "update"
        private const val PART = ".part"
        private const val TAG = ".tag"
    }
}
