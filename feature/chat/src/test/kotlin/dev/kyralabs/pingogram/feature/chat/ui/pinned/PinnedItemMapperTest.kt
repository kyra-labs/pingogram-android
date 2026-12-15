package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.replyTo
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatPeople
import dev.kyralabs.pingogram.feature.chat.ui.ChatTimeFormatter
import dev.kyralabs.pingogram.feature.chat.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.GroupPosition
import dev.kyralabs.pingogram.feature.chat.ui.MessageState
import dev.kyralabs.pingogram.feature.chat.ui.assertUniqueKeys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/**
 * [PinnedItemMapper] (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"): the pins as the conversation's bubbles,
 * each its own group, under a date separator per day, with unique keys though pins go by id and dates need not, and an
 * unchanged pin's bubble kept.
 */
class PinnedItemMapperTest {
    private val formatter = ChatTimeFormatter(ZoneOffset.UTC, Locale.US, is24HourClock = false, FakeTimePatterns())
    private val mapper = PinnedItemMapper()

    private fun items(vararg pins: Message): List<ChatItem> =
        mapper.map(
            PinnedSources(
                chat = ChatFixtures.chat(),
                messages = MessageState(ChatFixtures.history(*pins), emptyMap(), emptySet()),
                people = ChatPeople(users = emptyMap(), myUserId = null, chats = emptyMap()),
                now = NOW,
                timeFormatter = formatter,
            ),
        )

    @Test
    fun `pins of one sender a minute apart are each their own group, under their day`() {
        val items = items(message(2, date = DAY_1.plusSeconds(60)), message(1, date = DAY_1))

        assertEquals(listOf<Any>(2L, 1L, "date:${DAY_1.epochDay}"), items.map { it.key })
        assertTrue(items.filterIsInstance<ChatItem.Bubble>().all { it.position == GroupPosition.Single })
    }

    @Test
    fun `days out of the ids' order get a separator wherever the day changes, every key once`() {
        val items =
            items(
                message(4, date = DAY_1),
                message(3, date = DAY_2),
                message(2, date = DAY_1),
                message(1, date = DAY_2),
            )

        assertUniqueKeys(items)
        val first = DAY_1.epochDay
        val second = DAY_2.epochDay
        // Newest first: the first time a day shows keeps its plain key, the repeat adds the pin it heads.
        assertEquals(
            listOf<Any>(4L, "date:$first", 3L, "date:$second", 2L, "date:$first:2", 1L, "date:$second:1"),
            items.map { it.key },
        )
    }

    @Test
    fun `a pin that did not change keeps its bubble when another is pinned`() {
        val older = message(1, date = DAY_1)
        val before = items(older).first()

        val after = items(message(2, date = DAY_2), older)

        assertSame(before, after.single { it.key == 1L })
        assertNotSame(before, after.first())
    }

    @Test
    fun `a pin replying to another pin quotes it from the pins`() {
        val items = items(message(2, date = DAY_2, replyTo = replyTo(1)), message(1, date = DAY_1))

        val reply = items.filterIsInstance<ChatItem.Bubble>().first().reply
        assertEquals(1L, reply?.messageId)
    }

    private val Instant.epochDay: Long get() = LocalDate.ofInstant(this, ZoneOffset.UTC).toEpochDay()

    private companion object {
        val NOW: Instant = Instant.parse("2026-10-18T12:00:00Z")
        val DAY_1: Instant = Instant.parse("2026-10-15T12:00:00Z")
        val DAY_2: Instant = Instant.parse("2026-10-16T12:00:00Z")
    }
}
