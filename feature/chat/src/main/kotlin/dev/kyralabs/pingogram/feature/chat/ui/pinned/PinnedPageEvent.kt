package dev.kyralabs.pingogram.feature.chat.ui.pinned

/** What the user does on the pinned messages page. */
sealed interface PinnedPageEvent {
    data object OpenSearch : PinnedPageEvent

    /** Back or the search's close: the search and its words go. */
    data object CloseSearch : PinnedPageEvent

    data class Search(
        val query: String,
    ) : PinnedPageEvent

    data class Jump(
        val messageId: Long,
    ) : PinnedPageEvent

    /** The photo, video or GIF of message [messageId] was tapped: it opens in the media viewer. */
    data class OpenMedia(
        val messageId: Long,
    ) : PinnedPageEvent

    /** A hidden spoiler of message [messageId] was tapped: every spoiler of its text shows. */
    data class RevealSpoilers(
        val messageId: Long,
    ) : PinnedPageEvent

    /** Download the file [fileId] of a pinned document. */
    data class DownloadFile(
        val fileId: Int,
    ) : PinnedPageEvent

    /** Stop downloading the file [fileId]; what was downloaded stays. */
    data class CancelDownload(
        val fileId: Int,
    ) : PinnedPageEvent

    /** The downloaded document [fileId] of pin [messageId] was tapped, to open it. */
    data class OpenFile(
        val messageId: Long,
        val fileId: Int,
    ) : PinnedPageEvent

    data class Copy(
        val messageId: Long,
    ) : PinnedPageEvent

    data class Unpin(
        val messageId: Long,
    ) : PinnedPageEvent

    /** "Unpin all" in the top bar's menu: asks first. */
    data object UnpinAll : PinnedPageEvent

    data object ConfirmUnpinAll : PinnedPageEvent

    data object DismissUnpinAll : PinnedPageEvent

    /** The oldest pin loaded came near the list's top: the next older page loads, if there is one. */
    data object LoadOlder : PinnedPageEvent

    data object Retry : PinnedPageEvent
}
