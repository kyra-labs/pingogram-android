package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

/** When a message was sent, as its actions word it ([ChatTimeFormatter.sentAt]). */
class ChatTimeFormatterTest {
    private val formatter = ChatTimeFormatter(ZoneOffset.UTC, Locale.US, is24HourClock = false, FakeTimePatterns())

    private fun sentAt(sent: String) =
        formatter.sentAt(Instant.parse(sent).epochSecond, now = Instant.parse("2026-10-18T09:41:30Z"))

    private fun at(
        day: UiText,
        time: String,
    ) = UiText.resource(R.string.message_actions_sent_at, day, time)

    @Test
    fun `a message of today or yesterday names the day by that word`() {
        assertEquals(at(UiText.resource(R.string.chat_date_today), "9:15 AM"), sentAt("2026-10-18T09:15:00Z"))
        assertEquals(at(UiText.resource(R.string.chat_date_yesterday), "11:59 PM"), sentAt("2026-10-17T23:59:59Z"))
    }

    @Test
    fun `an older one names its date, with the year where it is another`() {
        assertEquals(at(UiText.Plain("Tuesday, March 17"), "8:00 PM"), sentAt("2026-03-17T20:00:00Z"))
        assertEquals(at(UiText.Plain("December 31, 2025"), "8:00 PM"), sentAt("2025-12-31T20:00:00Z"))
    }
}
