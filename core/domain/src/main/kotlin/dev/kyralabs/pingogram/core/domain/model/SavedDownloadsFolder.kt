package dev.kyralabs.pingogram.core.domain.model

/** The folder chosen for "Save to Downloads" as the settings keep it: its tree URI ([treeUri]) and its [name]. */
data class SavedDownloadsFolder(
    val treeUri: String,
    val name: String,
)
