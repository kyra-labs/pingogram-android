package dev.kyralabs.pingogram.feature.chat.ui.composer

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** The time on the round button while a slow mode makes the user wait ([sendWaitText]). */
@RunWith(RobolectricTestRunner::class)
class SendWaitTextTest {
    private fun english(seconds: Long) = sendWaitText(seconds, Locale.ENGLISH)

    @Test
    fun `ten minutes and more are whole minutes, below that minutes and seconds`() {
        assertEquals(listOf("15m", "10m", "9:59", "0:01"), listOf(900L, 600L, 599L, 1L).map(::english))
    }

    @Test
    fun `a started minute counts, so the text never promises too little`() {
        assertEquals(listOf("11m", "15m", "59m"), listOf(601L, 841L, 3540L).map(::english))
    }

    @Test
    fun `an hour, and the last started minute before it, is an hour`() {
        assertEquals(listOf("1h", "1h", "1h"), listOf(3600L, 3541L, 3601L).map(::english))
    }

    @Test
    fun `the second TDLib adds above an hour still reads as one hour, in every language`() {
        val seconds = listOf(3600L, 3541L, 3601L)

        assertEquals(List(seconds.size) { "1h" }, seconds.map(::english))
        assertEquals(List(seconds.size) { "1 Std." }, seconds.map { sendWaitText(it, Locale.GERMAN) })
    }

    @Test
    fun `each language writes its own short form, some of them longer`() {
        val german = Locale.GERMAN
        val russian = Locale.forLanguageTag("ru")

        assertEquals(listOf("15 Min.", "1 Std."), listOf(900L, 3600L).map { sendWaitText(it, german) })
        assertEquals(listOf("15 мин", "1 ч"), listOf(900L, 3600L).map { sendWaitText(it, russian) })
    }
}
