package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.feature.chat.ui.TallMessage.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a message taller than its room is, a list from 100 to 900 and a room from 80 to 400 ([TallMessage]). */
class TallMessageTest {
    @Test
    fun `at first it shows what the list shows, at the same place`() {
        val message = around(pressed = 850, whole = Span(-600, 1_500))

        assertEquals(Span(100, 900), message.window(progress = 0f, scrolled = 0f))
        assertEquals(-600, message.top(progress = 0f, scrolled = 0f))
        // Also where it was scrolled by less than a pixel shows.
        assertEquals(-600, message.top(progress = 0f, scrolled = 0.9f))
    }

    @Test
    fun `it does not move where the pressed line is in the room`() {
        listOf(104, 250, 376).forEach { pressed ->
            val message = around(pressed, whole = Span(-600, 1_500))

            assertEquals("Pressed at $pressed", 0, message.shift)
            assertEquals(ROOM, message.window(progress = 1f, scrolled = 0f))
        }
    }

    @Test
    fun `it moves just far enough to show the whole pressed line`() {
        assertEquals(-24, around(pressed = 400, whole = Span(-600, 1_500)).shift)
        assertEquals(-474, around(pressed = 850, whole = Span(-600, 1_500)).shift)
        // Under the reactions, where they end below the list's top.
        assertEquals(20, around(pressed = 120, whole = Span(-600, 1_500), room = Span(116, 400)).shift)
    }

    @Test
    fun `where it starts or ends in the room, so do its edges, with a few lines in between`() {
        val start = around(pressed = 340, whole = Span(320, 2_000))
        assertEquals(Span(320, 400), start.window(progress = 1f, scrolled = 0f))

        val end = around(pressed = 200, whole = Span(-1_500, 220))
        assertEquals(Span(80, 220), end.window(progress = 1f, scrolled = 0f))

        val firstLine = around(pressed = 370, whole = Span(360, 2_000))
        assertEquals(Span(400 - KEPT, 400), firstLine.window(progress = 1f, scrolled = 0f))
    }

    @Test
    fun `it scrolls from its first line to its last, and not past them`() {
        val message = around(pressed = 250, whole = Span(-600, 1_500))

        assertEquals(ROOM.top, message.top(progress = 1f, scrolled = message.scrollStart))
        assertEquals(ROOM.bottom, message.top(progress = 1f, scrolled = message.scrollEnd) + message.whole.height)
    }

    @Test
    fun `where it starts in the room, scrolling on fills the room first`() {
        val message = around(pressed = 340, whole = Span(320, 2_000))

        assertEquals(0f, message.scrollStart)
        assertEquals(Span(220, 400), message.inRoom(scrolled = 100f))
        assertEquals(ROOM, message.inRoom(scrolled = 240f))
        assertEquals(ROOM, message.inRoom(scrolled = message.scrollEnd))
    }

    @Test
    fun `a key presses no line, so the middle of what shows stays in view`() {
        val message = around(pressed = null, whole = Span(-600, 1_500))

        val middle = 500 + message.shift
        assertTrue("$middle", middle in ROOM.top + LINE..ROOM.bottom - LINE)
    }

    private fun around(
        pressed: Int?,
        whole: Span,
        room: Span = ROOM,
    ): TallMessage {
        val shown = Span(maxOf(whole.top, LIST.top), minOf(whole.bottom, LIST.bottom))
        return TallMessage(whole, shown, room).keeping(pressed, LINE, KEPT)
    }

    private companion object {
        val LIST = Span(100, 900)
        val ROOM = Span(80, 400)
        const val LINE = 24
        const val KEPT = 72
    }
}
