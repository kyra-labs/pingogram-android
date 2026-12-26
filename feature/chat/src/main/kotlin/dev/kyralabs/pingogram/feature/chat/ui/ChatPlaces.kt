package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where a conversation's list rests: its newest message on screen, [messageId], and how far that is scrolled
 * ([scroll]). At the very bottom of the chat, [atEnd], the place is its newest message, whatever that is by then.
 */
data class ListPlace(
    val messageId: Long,
    val scroll: EntryScroll = EntryScroll(),
    val atEnd: Boolean = false,
)

/**
 * How far an entry of the message list, [height] high, is scrolled [below] the bottom of the list, in pixels; negative
 * where it ends above it, with another entry below (a sponsored message).
 */
@Immutable
data class EntryScroll(
    val below: Int = 0,
    val height: Int = 0,
) {
    /**
     * The same for the entry [newHeight] high: the same part of it stays at the bottom after a rotation, with another
     * font size, or once the message was edited.
     */
    fun at(newHeight: Int): Int = if (below > 0 && height > 0) (below.toLong() * newHeight / height).toInt() else below
}

/**
 * Where the user left each conversation, for as long as the process lives ([ListPlace]): the newest message its list
 * showed and how far that was scrolled, by account, chat and topic. A conversation opened again opens there
 * ([ChatWindow]), unless something new is unread.
 * Two accounts in the same chat each keep their own place, and the demo its own, so switching accounts never carries
 * one account's place over to another; the [account] is the one the screens show when the conversation opens.
 */
@Singleton
class ChatPlaces internal constructor(
    private val account: () -> Int = { 0 },
) {
    @Inject
    constructor(graphs: AccountGraphs, demo: DemoRepository) : this(
        account = { if (demo.isDemo.value) DEMO_ACCOUNT else graphs.activeSlot.value },
    )

    private val places = ConcurrentHashMap<Key, ListPlace>()

    /**
     * The place of chat [chatId]'s conversation (of its [topic], if not null) in the account the screens show now,
     * also kept in [savedState].
     */
    internal fun place(
        chatId: Long,
        topic: MessageTopic?,
        savedState: SavedStateHandle,
    ): Place = Place(Key(account(), chatId, topic), savedState)

    /**
     * One conversation's place, kept in its [savedState] for after process death ([ChatWindow.KEY_SHOWN_MESSAGE],
     * [ChatWindow.KEY_SHOWN_SCROLL]) and among the [places] for when it opens again in this process.
     */
    internal inner class Place(
        private val key: Key,
        private val savedState: SavedStateHandle,
    ) {
        /** Where the list was when the user last left the conversation; null if never shown. */
        val left: ListPlace? get() = places[key]

        /** Where the list was before process death, if its state was saved. */
        val restored: ListPlace?
            get() {
                val messageId = savedState.get<Long>(ChatWindow.KEY_SHOWN_MESSAGE) ?: return null
                val scroll = savedState.get<IntArray>(ChatWindow.KEY_SHOWN_SCROLL)
                return ListPlace(messageId, scroll?.let { EntryScroll(it[0], it[1]) } ?: EntryScroll())
            }

        /** The newest message the list shows is [messageId]; how far it is scrolled follows once the list rests. */
        fun shown(messageId: Long) = rested(left?.takeIf { it.messageId == messageId } ?: ListPlace(messageId))

        /** The list came to rest at [place]. */
        fun rested(place: ListPlace) {
            savedState[ChatWindow.KEY_SHOWN_MESSAGE] = place.messageId
            savedState[ChatWindow.KEY_SHOWN_SCROLL] = intArrayOf(place.scroll.below, place.scroll.height)
            places[key] = place
        }
    }

    /** A conversation of [account] (a slot, or [DEMO_ACCOUNT]): chat [chatId], and its [topic] if any. */
    internal data class Key(
        val account: Int,
        val chatId: Long,
        val topic: MessageTopic?,
    )

    internal companion object {
        /** The demo's key, apart from every account's slot (0 and up). */
        const val DEMO_ACCOUNT = -1
    }
}
