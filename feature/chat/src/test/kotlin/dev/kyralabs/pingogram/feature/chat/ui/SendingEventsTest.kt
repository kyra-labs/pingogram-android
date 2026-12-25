package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Location
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import dev.kyralabs.pingogram.feature.chat.ui.panel.sticker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [sendsNow]: which events send a new message to the chat now, so a slow mode's wait holds them back. */
class SendingEventsTest {
    private val later = SendOptions(scheduledAt = 1_800_000_000)
    private val animation =
        Animation(2, 320, 240, "video/mp4", minithumbnail = null, thumbnail = null, file = FileRef(10, 100))
    private val here = DeviceLocation(Location(51.4978, -0.1745), accuracyMeters = 12f)
    private val press = BotKeyboardEvent.Press(1, BotButtonPosition(0, 0))

    private fun keyboardFiles(route: ReceivedRoute) =
        ChatEvent.KeyboardFiles(listOf("content://keyboard/1"), isMedia = true, route = route, grant = null)

    /** The events of [events] that [sendsNow] does not answer [expected] for. */
    private fun wrong(
        events: List<ChatEvent>,
        expected: Boolean,
        isEditing: Boolean = false,
        sendsText: Boolean = true,
    ) = events.filter { it.sendsNow(isEditing) { sendsText } != expected }.map { it.toString() }

    @Test
    fun `every event that sends a new message now is held`() {
        val sending =
            listOf(
                ChatEvent.Send(),
                VoiceEvent.Start(),
                ChatEvent.SendSticker(sticker(1)),
                ChatEvent.SendAnimation(animation),
                ChatEvent.Wave(1),
                ChatEvent.AttachContact("content://contacts/1"),
                ChatEvent.Resend(1),
                ChatEvent.SendAttachments(),
                ChatEvent.SendLocation(here),
                ChatEvent.SendPoll(),
                ChatEvent.SendChecklist(),
                InlineBotEvent.Send(1, "result"),
                keyboardFiles(ReceivedRoute.Sticker),
                BotEvent.SendCommand("/help"),
                BotEvent.ConfirmCommand,
                BotEvent.Start,
                BotKeyboardEvent.SharePhone,
                press,
            )

        assertEquals(emptyList<String>(), wrong(sending, expected = true))
    }

    @Test
    fun `the save of an edit is not held`() {
        assertEquals(emptyList<String>(), wrong(listOf(ChatEvent.Send()), expected = false, isEditing = true))
    }

    @Test
    fun `a message scheduled for later is not held`() {
        val scheduled =
            listOf(
                ChatEvent.Send(later),
                ChatEvent.SendAttachments(later),
                ChatEvent.SendLocation(here, later),
                ChatEvent.SendPoll(later),
                ChatEvent.SendChecklist(later),
                InlineBotEvent.Send(1, "result", later),
            )

        assertEquals(emptyList<String>(), wrong(scheduled, expected = false))
    }

    @Test
    fun `keyboard files that open the preview are not held`() {
        val preview = listOf(keyboardFiles(ReceivedRoute.Preview))

        assertEquals(emptyList<String>(), wrong(preview, expected = false))
    }

    @Test
    fun `a keyboard button that does not send its text is not held`() {
        assertEquals(emptyList<String>(), wrong(listOf(press), expected = false, sendsText = false))
    }

    @Test
    fun `what sends no new message is still allowed`() {
        val allowed =
            listOf(
                ChatEvent.CancelReply,
                ChatEvent.ComposerFocusChanged(true),
                ChatEvent.Edit(1),
                ChatEvent.ToggleReaction(1, ReactionLabel.Emoji("👍")),
                ChatEvent.Delete(1),
                ChatEvent.ConfirmDelete(forEveryone = true),
                VoiceEvent.Send,
                VoiceEvent.Cancel,
                ChatEvent.AttachMedia(listOf("content://media/1")),
                ChatEvent.AttachFiles(listOf("content://files/1")),
                ChatEvent.OpenPoll,
            )

        assertEquals(emptyList<String>(), wrong(allowed, expected = false))
    }
}
