package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.ui.text.MentionTarget
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ForwardSource
import dev.kyralabs.pingogram.feature.chat.ui.PollEvent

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

    /** The "12 comments" or "3 replies" of message [messageId] was tapped: its thread opens above the page. */
    data class OpenThread(
        val messageId: Long,
    ) : PinnedPageEvent

    /** The location or venue of message [messageId] was tapped: it opens in a maps app. */
    data class OpenLocation(
        val messageId: Long,
    ) : PinnedPageEvent

    /** "Update Pingogram" on a pinned message this version cannot show: the latest release's page opens. */
    data object OpenUpdatePage : PinnedPageEvent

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

    /** The voice message, song or round video message [messageId] was tapped to play, or to pause. */
    data class PlayPause(
        val messageId: Long,
    ) : PinnedPageEvent

    /** The voice message or song [messageId] is to play from [fraction] (0–1) of its length. */
    data class Seek(
        val messageId: Long,
        val fraction: Float,
    ) : PinnedPageEvent

    /** The speed chip of what plays was tapped: speech plays at the next speed, now and from now on. */
    data object ChangePlaybackSpeed : PinnedPageEvent

    /** The page stopped (another screen above it, or the app in the background): what plays pauses. */
    data object Stopped : PinnedPageEvent

    /** A sender's avatar or name was tapped: their profile opens. */
    data class OpenProfile(
        val userId: Long,
    ) : PinnedPageEvent

    /** A chat a message names was tapped: it opens. */
    data class OpenChat(
        val chatId: Long,
    ) : PinnedPageEvent

    /** A mention was tapped: the profile, group or channel it names opens. */
    data class OpenMention(
        val target: MentionTarget,
    ) : PinnedPageEvent

    /** A forward's "Forwarded from …" was tapped: where it comes from opens. */
    data class OpenForwardSource(
        val source: ForwardSource,
    ) : PinnedPageEvent

    /** A poll's answer, its "Vote" or its voters were tapped, or its voters' sheet asked for more or closed. */
    data class Poll(
        val event: PollEvent,
    ) : PinnedPageEvent

    /**
     * The conversation's message menu ([PinnedMenu]): a long press, a reaction badge, the menu's actions, or a screen
     * reader's actions for a pin.
     */
    data class Menu(
        val event: ChatEvent,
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
