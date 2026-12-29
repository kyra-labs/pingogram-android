package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which of a message's actions its menu shows at once and which are under "More" (`REQUIREMENTS.md` FR-C6). */
class MenuActionsTest {
    private val all = MessageAction.entries.toImmutableList()

    @Test
    fun `with nothing switched off, everything shows and nothing is under More`() {
        assertEquals(MenuActions(all, persistentListOf()), menuActions(all, emptySet()))
    }

    @Test
    fun `what is switched off keeps its order under More, reporting too`() {
        val actions =
            persistentListOf(MessageAction.Reply, MessageAction.Copy, MessageAction.Forward, MessageAction.Report)

        val menu = menuActions(actions, setOf(MessageMenuItem.Report, MessageMenuItem.Copy))

        assertEquals(listOf(MessageAction.Reply, MessageAction.Forward), menu.shown)
        assertEquals(listOf(MessageAction.Copy, MessageAction.Report), menu.underMore)
    }

    @Test
    fun `one switch counts for an action and what takes its place`() {
        mapOf(
            MessageMenuItem.SeenBy to setOf(MessageAction.SeenBy, MessageAction.Reactions),
            MessageMenuItem.Translate to setOf(MessageAction.Translate, MessageAction.ShowOriginal),
            MessageMenuItem.Summarize to setOf(MessageAction.Summarize, MessageAction.ShowFullText),
            MessageMenuItem.CopyLink to setOf(MessageAction.CopyLink, MessageAction.CopyThreadLink),
            MessageMenuItem.Pin to setOf(MessageAction.Pin, MessageAction.PinForSelf, MessageAction.Unpin),
        ).forEach { (item, actions) ->
            assertEquals(actions, menuActions(all, setOf(item)).underMore.toSet())
        }
    }

    @Test
    fun `replying, deleting, sending again and what only polls and stickers offer always show`() {
        val menu = menuActions(all, MessageMenuItem.entries.toSet())

        assertEquals(
            setOf(
                MessageAction.Resend,
                MessageAction.Reply,
                MessageAction.PollStatistics,
                MessageAction.StickerSet,
                MessageAction.RetractVote,
                MessageAction.StopPoll,
                MessageAction.SaveToGallery,
                MessageAction.Delete,
            ),
            menu.shown.toSet(),
        )
    }

    @Test
    fun `with the reactions switched off, React comes first where the user can`() {
        val off = setOf(MessageMenuItem.Reactions)
        val sheet = ChatPreviewData.incomingMessageActions
        val onlyShown = sheet.copy(picker = sheet.picker?.copy(sections = persistentListOf()))

        assertEquals(listOf(MessageAction.React) + sheet.actions, sheet.offeredActions(off))
        assertEquals(sheet.actions, sheet.offeredActions(emptySet()))
        assertEquals(sheet.actions, sheet.copy(picker = null).offeredActions(off))
        assertEquals(sheet.actions, onlyShown.offeredActions(off))
        assertEquals(listOf(MessageAction.React), menuActions(sheet.offeredActions(off), off).underMore)
    }

    @Test
    fun `among the pinned messages, unpinning shows whatever is switched off`() {
        val off = persistentSetOf(MessageMenuItem.Pin, MessageMenuItem.Copy)

        assertEquals(setOf(MessageMenuItem.Copy), off.amongPins())
    }
}
