package dev.kyralabs.pingogram.feature.chat.ui.player

import dev.kyralabs.pingogram.core.ui.text.UiText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import dev.kyralabs.pingogram.core.ui.R as UiR

/** What the controls outside the conversation say plays ([lines]). */
class NowPlayingLinesTest {
    private val voice = UiText.resource(UiR.string.preview_voice_message)

    private fun playing(
        kind: NowPlaying.Kind = NowPlaying.Kind.Voice,
        origin: MessageOrigin? = MessageOrigin(0, UiText.Plain("Ada Lovelace"), "Book club"),
        title: String? = null,
        performer: String? = null,
    ) = NowPlaying(
        chatId = 1,
        messageId = 2,
        kind = kind,
        title = title,
        performer = performer,
        isPlaying = true,
        isLoaded = true,
        hasPrevious = false,
        hasNext = false,
        origin = origin,
        durationMillis = 0,
        speed = 1f,
        positionMillis = { 0 },
        progress = { 0f },
    )

    @Test
    fun `a voice message shows its sender over its chat`() {
        assertEquals(NowPlayingLines(UiText.Plain("Ada Lovelace"), UiText.Plain("Book club")), playing().lines())
    }

    @Test
    fun `where the chat is the sender's, what it is stands in for the chat`() {
        val private = playing(origin = MessageOrigin(0, UiText.Plain("Ada Lovelace"), "Ada Lovelace"))

        assertEquals(NowPlayingLines(UiText.Plain("Ada Lovelace"), voice), private.lines())
    }

    @Test
    fun `until its origin is known, a voice message shows what it is`() {
        assertEquals(NowPlayingLines(voice, null), playing(origin = null).lines())
    }

    @Test
    fun `a song shows its title over its performer, or its chat without one`() {
        val song = playing(NowPlaying.Kind.Song, title = "Moonlight Sonata", performer = "Beethoven")
        val untitled = playing(NowPlaying.Kind.Song, title = " ", performer = null)

        assertEquals(NowPlayingLines(UiText.Plain("Moonlight Sonata"), UiText.Plain("Beethoven")), song.lines())
        assertEquals(
            NowPlayingLines(UiText.resource(UiR.string.preview_audio), UiText.Plain("Book club")),
            untitled.lines(),
        )
    }
}
