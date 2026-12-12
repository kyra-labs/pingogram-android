package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatPeople
import dev.kyralabs.pingogram.feature.chat.ui.ChatTimeFormatter
import dev.kyralabs.pingogram.feature.chat.ui.GroupPosition
import dev.kyralabs.pingogram.feature.chat.ui.ItemInputs
import dev.kyralabs.pingogram.feature.chat.ui.ItemSources
import dev.kyralabs.pingogram.feature.chat.ui.MessageState
import dev.kyralabs.pingogram.feature.chat.ui.NO_UNREAD_DIVIDER
import dev.kyralabs.pingogram.feature.chat.ui.inputsOf
import dev.kyralabs.pingogram.feature.chat.ui.itemUnits
import dev.kyralabs.pingogram.feature.chat.ui.textOrCaption
import dev.kyralabs.pingogram.feature.chat.ui.toItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import java.time.LocalDate

/**
 * What the page's items are made from, as of one emission: the [chat], its pins that the search keeps ([messages]: the
 * pins as a history, newest first as the repository gives them, the messages they reply to that were fetched, those
 * whose spoilers were revealed), who they name, and the minute and formatter of the dates.
 */
internal class PinnedSources(
    val chat: Chat,
    val messages: MessageState,
    val people: ChatPeople,
    val now: Instant,
    val timeFormatter: ChatTimeFormatter,
) {
    val pins: List<Message> get() = messages.history.messages
}

/**
 * Maps the pins to the conversation's [ChatItem]s, newest first for the list's reverse layout (`docs/DESIGN_SYSTEM.md`
 * §13.5 "Pinned messages page"): the bubbles the conversation would show for them ([inputsOf], [toItem]), each pin its
 * own group, as pins are rarely sent together, under a date separator per day, as in the conversation.
 *
 * As [ChatItemMapper][dev.kyralabs.pingogram.feature.chat.ui.ChatItemMapper] does, a pin is mapped again only when what
 * it shows changed. Not thread-safe: one flow collection uses it at a time.
 */
internal class PinnedItemMapper {
    private var previous: Map<Any, MappedItem> = emptyMap()

    fun map(sources: PinnedSources): ImmutableList<ChatItem> {
        if (sources.pins.isEmpty()) {
            previous = emptyMap()
            return persistentListOf()
        }
        val formatter = sources.timeFormatter
        val today = sources.now.atZone(formatter.zone).toLocalDate()
        val units = itemUnits(sources.pins)
        val days = units.map { formatter.day(it.newest.date) }
        val itemSources = sources.toItemSources(today)
        val labels = HashMap<LocalDate, UiText>()
        val separated = HashSet<LocalDate>()
        val mapped = HashMap<Any, MappedItem>(units.size * 2)
        val items = ArrayList<ChatItem>(units.size * 2)
        for (index in units.indices) {
            val unit = units[index]
            val day = days[index]
            val label = labels.getOrPut(day) { formatter.dateLabel(day, today) }
            val inputs = itemSources.inputsOf(unit, GroupPosition.Single, label)
            val item = previous[unit.key]?.takeIf { it.inputs == inputs } ?: MappedItem(inputs, inputs.toItem())
            mapped[unit.key] = item
            items += item.item
            if (days.getOrNull(index + 1) != day) {
                // Pins go by message id, which dates need not follow: a day that comes again is keyed by its pin.
                val heads = if (separated.add(day)) null else unit.key
                items += ChatItem.DateSeparator(day.toEpochDay(), label, heads)
            }
        }
        previous = mapped
        return items.toImmutableList()
    }

    private class MappedItem(
        val inputs: ItemInputs,
        val item: ChatItem,
    )
}

/** The conversation's item sources for the pins, without an unread divider. */
private fun PinnedSources.toItemSources(today: LocalDate): ItemSources =
    ItemSources(
        chat = chat,
        messages = messages,
        people = people,
        unreadAfterId = NO_UNREAD_DIVIDER,
        today = today,
        timeFormatter = timeFormatter,
        now = now,
    )

/**
 * What the page's search looks through in a pinned message: its text, its file's name and its link's title and host.
 */
internal fun Message.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val content = content
    val haystack =
        listOfNotNull(
            content.textOrCaption.text,
            (content as? MessageContent.Document)?.document?.fileName,
            (content as? MessageContent.Text)?.linkPreview?.let { "${it.title} ${it.siteName} ${it.displayUrl}" },
        )
    return query.trim().split(WHITESPACE).all { word -> haystack.any { it.contains(word, ignoreCase = true) } }
}

private val WHITESPACE = Regex("\\s+")
