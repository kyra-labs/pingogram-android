package dev.kyralabs.pingogram.core.domain.model

/** How a download of an update ended. */
enum class AppUpdateDownloadResult {
    /** The whole file is there and checked: it is Pingogram's, and newer than the installed one. */
    Ready,

    /** The phone is offline; what is there stays, and the download goes on once it is online again. */
    Offline,

    /** Online, but GitHub could not be reached; what is there stays. */
    NoConnection,

    /** Not enough free space for the file and its installation. */
    NoRoom,

    /** The file is not the one the release names, or not Pingogram's. It is deleted. */
    NotGenuine,
}
