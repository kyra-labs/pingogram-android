package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshots.Snapshot
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.usecase.CheckSlowMode
import dev.kyralabs.pingogram.core.navigation.ForwardRoute
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.durationUiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.BASIC_GROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.basicGroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardResults
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardSheet
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardViewModel
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * The forward sheet before a send (`REQUIREMENTS.md` FR-C6): while a picked chat's slow mode would refuse what goes,
 * nothing is forwarded to anyone, the sheet stays with its picks and comment, and says which chat and why.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ForwardSlowModeTest : ChatViewModelHarness() {
    private val time = TestTimeSource()

    /** A group in slow mode with no wait running. */
    private val slow = SlowMode(delaySeconds = 30, sendAllowedAt = null)

    /** Messages [ids] of Ada's chat in the forward sheet, those in [album] as one album. */
    private fun TestScope.forwarding(
        vararg ids: Long = longArrayOf(1),
        album: Set<Long> = emptySet(),
    ): ForwardViewModel {
        users.setUsers(user(ME), user(ADA, firstName = "Ada"))
        val ada = chat(title = "Ada Lovelace")
        val club = chat(id = OTHER_GROUP, type = ChatType.BasicGroup(OTHER_BASIC_GROUP), title = "Club")
        chats.setChats(ada, chat(id = ME, title = "Me"), groupChat, club)
        chats.mainList.value = listOf(ada, groupChat, club)
        groups.basicGroupMap.value =
            mapOf(
                BASIC_GROUP_ID to basicGroup(memberCount = 3),
                OTHER_BASIC_GROUP to basicGroup(memberCount = 3).copy(id = OTHER_BASIC_GROUP),
            )
        messages.onMessage =
            { _, id -> Outcome.Success(message(id, mediaAlbumId = if (id in album) ALBUM else 0)) }
        val viewModel =
            ForwardViewModel(
                route = ForwardRoute(PRIVATE_CHAT, ids.toList()),
                chats = chats,
                messages = messages,
                search = search,
                users = users,
                groups = groups,
                actions = messageActions,
                dispatcher = StandardTestDispatcher(testScheduler),
                applicationScope = backgroundScope,
                results = ForwardResults(),
                targetPreferences = TargetPreferences(slowMode = CheckSlowMode(slowModes)),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.sheet.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.send(
        viewModel: ForwardViewModel,
        vararg events: ForwardEvent,
    ) {
        events.forEach {
            viewModel.onEvent(it)
            runCurrent()
        }
    }

    private fun TestScope.pick(
        viewModel: ForwardViewModel,
        vararg chatIds: Long,
    ) = chatIds.forEach { send(viewModel, ForwardEvent.ToggleTarget(it)) }

    /** Writes [text] as the whole comment, and lets the change be seen as a frame would. */
    private fun TestScope.comment(
        viewModel: ForwardViewModel,
        text: String,
    ) {
        viewModel.comment.state.clearText()
        viewModel.comment.state.edit { append(text) }
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private val ForwardViewModel.shown: ForwardSheet get() = sheet.value!!

    private fun assertRefused(
        viewModel: ForwardViewModel,
        refusal: UiText,
        picked: Set<Long>,
        comment: String = "",
    ) {
        assertEquals(emptyList<String>(), messageActions.calls)
        assertFalse(viewModel.closed.value)
        assertEquals(refusal, viewModel.shown.refusal)
        assertFalse(viewModel.shown.isCleared)
        assertEquals(picked, viewModel.shown.selectedIds.toSet())
        assertEquals(
            comment,
            viewModel.comment.state.text
                .toString(),
        )
    }

    private fun oneAtATime(title: String = "Group") =
        UiText.resource(R.string.forward_slow_mode_one, UiText.Plain(title))

    private fun chatsRefuse(count: Int) = UiText.plural(R.plurals.forward_slow_mode_chats, count, count)

    private fun forwardedTo(viewModel: ForwardViewModel): List<String> {
        assertTrue(viewModel.closed.value)
        return messageActions.calls.map { it.split(":")[3] }
    }

    @Test
    fun `a comment with one message into a slow mode group is refused`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, oneAtATime(), setOf(GROUP_CHAT), "Look")
        }

    @Test
    fun `several messages that are no album are refused`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, oneAtATime(), setOf(GROUP_CHAT))
        }

    @Test
    fun `an album with another message is several messages`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2, 3, album = setOf(1, 2))
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, oneAtATime(), setOf(GROUP_CHAT))
        }

    @Test
    fun `one album without a comment is one message, and goes`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2, album = setOf(1, 2))
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.Send)

            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `one album with a comment is refused`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2, album = setOf(1, 2))
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, oneAtATime(), setOf(GROUP_CHAT), "Look")
        }

    @Test
    fun `a blank comment is no message`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "  ")

            send(viewModel, ForwardEvent.Send)

            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `one message during the wait is refused with the time left at the tap, rounded up`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = SlowMode(delaySeconds = 60, sendAllowedAt = time.markNow() + 45.seconds)
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)
            time += 500.milliseconds
            val expected =
                UiText.resource(R.string.forward_slow_mode_wait, UiText.Plain("Group"), durationUiText(45))

            send(viewModel, ForwardEvent.Send)
            assertRefused(viewModel, expected, setOf(GROUP_CHAT))
            time += 10.seconds
            advanceTimeBy(10_000)
            runCurrent()

            assertRefused(viewModel, expected, setOf(GROUP_CHAT))
        }

    @Test
    fun `a group without slow mode for the user gets the comment and the message`() =
        runViewModelTest {
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ForwardEvent.Send)

            assertEquals(listOf(GROUP_CHAT), slowModes.asked)
            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `a slow mode that cannot be read is let through after the limit`() =
        runViewModelTest {
            slowModes.unknown += GROUP_CHAT
            val viewModel = forwarding(1, 2)
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.Send)
            advanceTimeBy(LIMIT - 1)
            runCurrent()
            assertEquals(emptyList<String>(), messageActions.calls)
            assertNull(viewModel.shown.refusal)
            advanceTimeBy(1)
            runCurrent()

            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `one refusing group among the picked chats keeps everything from everyone`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, ME, GROUP_CHAT, PRIVATE_CHAT)

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, oneAtATime(), setOf(ME, GROUP_CHAT, PRIVATE_CHAT))
        }

    @Test
    fun `two refusing groups are counted`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            slowModes.slowModes[OTHER_GROUP] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, ME, GROUP_CHAT, OTHER_GROUP)

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, chatsRefuse(2), setOf(ME, GROUP_CHAT, OTHER_GROUP))
        }

    @Test
    fun `a refusing group that a search hides is counted rather than named`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, GROUP_CHAT)
            send(viewModel, ForwardEvent.QueryChanged("nothing like it"))
            advanceTimeBy(DEBOUNCE + 1)
            runCurrent()

            send(viewModel, ForwardEvent.Send)

            assertRefused(viewModel, chatsRefuse(1), setOf(GROUP_CHAT))
        }

    @Test
    fun `removing the comment takes the refusal away, and the send then goes`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "Look")
            send(viewModel, ForwardEvent.Send)

            comment(viewModel, "")

            assertNull(viewModel.shown.refusal)
            assertEquals(emptyList<String>(), messageActions.calls)
            send(viewModel, ForwardEvent.Send)
            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `unticking the group takes the refusal away, and the send then goes to the others`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, ME, GROUP_CHAT)
            send(viewModel, ForwardEvent.Send)

            pick(viewModel, GROUP_CHAT)

            assertNull(viewModel.shown.refusal)
            assertEquals(emptyList<String>(), messageActions.calls)
            send(viewModel, ForwardEvent.Send)
            assertEquals(listOf("$ME"), forwardedTo(viewModel))
        }

    @Test
    fun `a second tap on the same refusal keeps it and sends nothing`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.CheckSend, ForwardEvent.CheckSend)

            assertRefused(viewModel, oneAtATime(), setOf(GROUP_CHAT))
            assertEquals(listOf(GROUP_CHAT, GROUP_CHAT), slowModes.asked)
        }

    @Test
    fun `the same refusal to a second tap is a new answer, so it is felt and announced again`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, GROUP_CHAT)
            send(viewModel, ForwardEvent.CheckSend)
            val first = viewModel.shown.sendAnswers

            send(viewModel, ForwardEvent.CheckSend)

            assertEquals(first + 1, viewModel.shown.sendAnswers)
        }

    @Test
    fun `a passed check clears the sheet to close, which then sends without asking again`() =
        runViewModelTest {
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.CheckSend)

            assertTrue(viewModel.shown.isCleared)
            assertNull(viewModel.shown.refusal)
            assertFalse(viewModel.closed.value)
            assertEquals(emptyList<String>(), messageActions.calls)

            send(viewModel, ForwardEvent.Send)

            assertEquals(listOf(GROUP_CHAT), slowModes.asked)
            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `a change of picks after a passed check is checked again`() =
        runViewModelTest {
            slowModes.slowModes[OTHER_GROUP] = slow
            val viewModel = forwarding(1, 2)
            pick(viewModel, ME)
            send(viewModel, ForwardEvent.CheckSend)

            pick(viewModel, OTHER_GROUP)

            assertFalse(viewModel.shown.isCleared)
            send(viewModel, ForwardEvent.Send)
            assertRefused(viewModel, oneAtATime("Club"), setOf(ME, OTHER_GROUP))
        }

    @Test
    fun `a second tap while the check runs does not start another`() =
        runViewModelTest {
            slowModes.unknown += GROUP_CHAT
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)

            send(viewModel, ForwardEvent.Send)
            advanceTimeBy(LIMIT / 2)
            send(viewModel, ForwardEvent.Send, ForwardEvent.CheckSend)
            advanceTimeBy(LIMIT)
            runCurrent()

            assertEquals(listOf(GROUP_CHAT), slowModes.asked)
            assertEquals(listOf("$GROUP_CHAT"), forwardedTo(viewModel))
        }

    @Test
    fun `a change of picks while the check runs stops it`() =
        runViewModelTest {
            slowModes.unknown += GROUP_CHAT
            val viewModel = forwarding()
            pick(viewModel, GROUP_CHAT)
            send(viewModel, ForwardEvent.Send)

            pick(viewModel, ME)
            advanceTimeBy(LIMIT * 2)
            runCurrent()

            assertEquals(emptyList<String>(), messageActions.calls)
            assertFalse(viewModel.closed.value)
            assertFalse(viewModel.shown.isCleared)
        }

    private companion object {
        const val OTHER_GROUP = -600L
        const val OTHER_BASIC_GROUP = 60L
        const val ALBUM = 7L
        const val LIMIT = 1_500L
        const val DEBOUNCE = 300L
    }
}
