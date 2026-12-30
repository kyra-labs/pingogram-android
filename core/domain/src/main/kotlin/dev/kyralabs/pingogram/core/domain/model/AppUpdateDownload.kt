package dev.kyralabs.pingogram.core.domain.model

/** How far the download of an update is; [bytes] are on the phone in every state but [Ready], where all are. */
sealed interface AppUpdateDownload {
    val bytes: Long

    /** Not asked for, or stopped by the user, which keeps what is there. */
    data class NotStarted(
        override val bytes: Long = 0,
    ) : AppUpdateDownload

    data class Running(
        override val bytes: Long,
    ) : AppUpdateDownload

    /** The phone is offline; the download goes on by itself. */
    data class Waiting(
        override val bytes: Long,
    ) : AppUpdateDownload

    /** Whole and checked: it can be installed. */
    data class Ready(
        override val bytes: Long,
    ) : AppUpdateDownload

    /** It ended with [reason], which is neither "ready" nor "offline". */
    data class Failed(
        val reason: AppUpdateDownloadResult,
        override val bytes: Long,
    ) : AppUpdateDownload
}
