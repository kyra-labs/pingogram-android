package dev.kyralabs.pingogram.core.domain.model

/**
 * Where "Save to Downloads" puts files (`docs/DESIGN_SYSTEM.md` §6 "Downloads", "Folder and gallery"):
 * Download/Pingogram ([Default]) until the user picks a folder of their own ([Chosen]).
 */
sealed interface DownloadsFolder {
    /** Download/Pingogram, in the public Downloads collection. */
    data object Default : DownloadsFolder

    /**
     * The folder the user picked in the system folder picker, called [name]. While it cannot be reached ([isReachable]
     * false: deleted, or its access taken back) saving falls back to Download/Pingogram. It [keepsOutOfGallery] while a
     * `.nomedia` file in it keeps its pictures and videos out of gallery apps.
     */
    data class Chosen(
        val name: String,
        val isReachable: Boolean,
        val keepsOutOfGallery: Boolean,
    ) : DownloadsFolder
}

/**
 * What came of saving a file to Downloads (`SharedStorageRepository.saveToDownloads`): [Saved] where it should go,
 * [FellBack] into Download/Pingogram because the chosen folder could not be reached, or [Failed] anywhere.
 */
sealed interface DownloadsSave {
    /** In the chosen folder, or in Download/Pingogram while no folder is chosen. */
    data object Saved : DownloadsSave

    /** In Download/Pingogram, as the chosen folder, called [folderName], could not be written. */
    data class FellBack(
        val folderName: String,
    ) : DownloadsSave

    /** Nowhere. */
    data object Failed : DownloadsSave
}
