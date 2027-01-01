package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.PinnedMessages
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.ChatPeople
import dev.kyralabs.pingogram.feature.chat.ui.ChatTimeFormatter
import dev.kyralabs.pingogram.feature.chat.ui.MessageState
import dev.kyralabs.pingogram.feature.chat.ui.ReplyState
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import java.util.Locale

/**
 * Builds the pinned messages page's state from what [PinnedMessagesViewModel] follows: the count, the search and the
 * pins as the conversation's bubbles ([PinnedItemMapper]). Keeps the mapper and the time formatter from one state to
 * the next, so it runs on one dispatcher at a time. [showsUpdateLink] goes into every state.
 */
internal class PinnedPageStates(
    private val clock: WallClock,
    private val timePatterns: TimePatterns,
    private val locale: () -> Locale,
    private val showsUpdateLink: Boolean,
) {
    private var timeFormatter: ChatTimeFormatter? = null

    private val mapper = PinnedItemMapper()

    fun state(
        sources: Sources,
        search: Search,
        canUnpin: Boolean,
        confirm: Boolean,
        now: Instant,
    ): PinnedPageUiState {
        val loaded = sources.pins?.getOrNull()
        val query = search.query.takeIf { search.searching }.orEmpty()
        val content =
            when (val pins = sources.pins) {
                null -> {
                    PinnedPageContent.Loading
                }

                is Outcome.Failure -> {
                    PinnedPageContent.Error(pins.error)
                }

                is Outcome.Success -> {
                    val shown = pins.value.messages.filter { it.matches(query) }
                    if (shown.isEmpty()) {
                        PinnedPageContent.Empty(filtered = pins.value.messages.isNotEmpty())
                    } else {
                        PinnedPageContent.Content(mapper.map(sources.itemSources(shown, now)))
                    }
                }
            }
        return PinnedPageUiState(
            chatTitle = sources.chat.title,
            total = loaded?.totalCount ?: 0,
            reachedOldest = loaded?.reachedOldest ?: true,
            searching = search.searching,
            query = search.query,
            content = content,
            canUnpin = canUnpin,
            confirmUnpinAll = confirm,
            canCopy = !sources.chat.hasProtectedContent,
            showsUpdateLink = showsUpdateLink,
        )
    }

    private fun Sources.itemSources(
        shown: List<Message>,
        now: Instant,
    ): PinnedSources {
        val history = ChatHistory(shown.toImmutableList(), reachedStart = true)
        return PinnedSources(chat, MessageState(history, this.replies, this.revealedSpoilers), people, now, formatter())
    }

    /** When [message] was sent, for its actions. */
    fun sentAt(message: Message): UiText = formatter().sentAt(message.date, clock.now())

    /** The formatter for the current time zone, language and clock setting, which can change while the app runs. */
    private fun formatter(): ChatTimeFormatter {
        val zone = clock.zone()
        val locale = locale()
        val is24HourClock = timePatterns.is24HourClock()
        return timeFormatter?.takeIf { it.isFor(zone, locale, is24HourClock) }
            ?: ChatTimeFormatter(zone, locale, is24HourClock, timePatterns).also { timeFormatter = it }
    }

    /** The pins, what they name and reply to, and their spoilers shown. */
    class Sources(
        val pins: Outcome<PinnedMessages>?,
        val chat: Chat,
        val people: ChatPeople,
        val replies: Map<Long, ReplyState>,
        val revealedSpoilers: Set<Long>,
    )

    /** Whether the search is open, and its words. */
    data class Search(
        val searching: Boolean,
        val query: String,
    )
}
