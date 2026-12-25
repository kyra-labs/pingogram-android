package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshots.Snapshot
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ShareResult
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.core.domain.model.SharedStory
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.repository.ShareRepository
import dev.kyralabs.pingogram.core.domain.usecase.CheckSlowMode
import dev.kyralabs.pingogram.core.navigation.ShareRoute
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
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareClose
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareEvent
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareResults
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareSheet
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * The share sheet before a send (`REQUIREMENTS.md` FR-C6, FR-N2): while a picked chat's slow mode would refuse what
 * goes, nothing is shared with anyone, the sheet stays with its picks and comment, and says which chat and why. One
 * chat that only opens with the share is not checked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShareSlowModeTest : ChatViewModelHarness() {
    private val time = TestTimeSource()
    private val shares = FakeShareRepository()

    /** A group in slow mode with no wait running. */
    private val slow = SlowMode(delaySeconds = 30, sendAllowedAt = null)

    private val link = SharedContent(FormattedText("https://example.com", persistentListOf()))

    private fun files(count: Int) =
        SharedContent(files = List(count) { "content://$it" }.toImmutableList(), kind = AttachmentKind.Media)

    private fun TestScope.sharing(content: SharedContent = link): ShareViewModel {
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
        val inbox = ShareInbox()
        val viewModel =
            ShareViewModel(
                route = ShareRoute(inbox.offer(content)),
                inbox = inbox,
                chats = chats,
                search = search,
                users = users,
                groups = groups,
                shares = shares,
                dispatcher = StandardTestDispatcher(testScheduler),
                applicationScope = backgroundScope,
                results = ShareResults(),
                targetPreferences = TargetPreferences(slowMode = CheckSlowMode(slowModes)),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.sheet.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.send(
        viewModel: ShareViewModel,
        vararg events: ShareEvent,
    ) {
        events.forEach {
            viewModel.onEvent(it)
            runCurrent()
        }
    }

    private fun TestScope.pick(
        viewModel: ShareViewModel,
        vararg chatIds: Long,
    ) = chatIds.forEach { send(viewModel, ShareEvent.ToggleTarget(it)) }

    /** Writes [text] as the whole comment, and lets the change be seen as a frame would. */
    private fun TestScope.comment(
        viewModel: ShareViewModel,
        text: String,
    ) {
        viewModel.comment.state.clearText()
        viewModel.comment.state.edit { append(text) }
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    private val ShareViewModel.shown: ShareSheet get() = sheet.value!!

    private val sharedWith: List<List<Long>> get() = shares.calls.map { it.first }

    private fun assertRefused(
        viewModel: ShareViewModel,
        refusal: UiText,
        picked: Set<Long>,
        comment: String = "",
    ) {
        assertEquals(emptyList<List<Long>>(), sharedWith)
        assertNull(viewModel.closed.value)
        assertEquals(refusal, viewModel.shown.refusal)
        assertFalse(viewModel.shown.isCleared)
        assertEquals(picked, viewModel.shown.selectedIds.toSet())
        assertEquals(
            comment,
            viewModel.comment.state.text
                .toString(),
        )
    }

    private val oneAtATime = UiText.resource(R.string.forward_slow_mode_one, UiText.Plain("Group"))

    @Test
    fun `a comment with a link into a slow mode group keeps both from everyone`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ShareEvent.Send)

            assertRefused(viewModel, oneAtATime, setOf(PRIVATE_CHAT, GROUP_CHAT), "Look")
        }

    @Test
    fun `a link without a comment is one message, and goes`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.Send)

            assertEquals(ShareClose.Done, viewModel.closed.value)
            assertEquals(listOf(listOf(PRIVATE_CHAT, GROUP_CHAT)), sharedWith)
        }

    @Test
    fun `ten files are one album, and go`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing(files(10))
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.Send)

            assertEquals(listOf(listOf(PRIVATE_CHAT, GROUP_CHAT)), sharedWith)
        }

    @Test
    fun `eleven files are two albums, and refused`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing(files(11))
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.Send)

            assertRefused(viewModel, oneAtATime, setOf(PRIVATE_CHAT, GROUP_CHAT))
        }

    @Test
    fun `an album with a comment is refused`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing(files(3))
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ShareEvent.Send)

            assertRefused(viewModel, oneAtATime, setOf(PRIVATE_CHAT, GROUP_CHAT), "Look")
        }

    @Test
    fun `during the wait the share is refused with the time left at the tap`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = SlowMode(delaySeconds = 60, sendAllowedAt = time.markNow() + 45.seconds)
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)
            val expected =
                UiText.resource(R.string.forward_slow_mode_wait, UiText.Plain("Group"), durationUiText(45))

            send(viewModel, ShareEvent.Send)
            time += 10.seconds
            advanceTimeBy(10_000)
            runCurrent()

            assertRefused(viewModel, expected, setOf(PRIVATE_CHAT, GROUP_CHAT))
        }

    @Test
    fun `a group without slow mode for the user gets the comment and the link`() =
        runViewModelTest {
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ShareEvent.Send)

            assertEquals(listOf(Triple(listOf(PRIVATE_CHAT, GROUP_CHAT), link, "Look")), shares.calls)
        }

    @Test
    fun `a slow mode that cannot be read is let through after the limit`() =
        runViewModelTest {
            slowModes.unknown += GROUP_CHAT
            val viewModel = sharing(files(11))
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.Send)
            advanceTimeBy(LIMIT - 1)
            runCurrent()
            assertEquals(emptyList<List<Long>>(), sharedWith)
            advanceTimeBy(1)
            runCurrent()

            assertEquals(listOf(listOf(PRIVATE_CHAT, GROUP_CHAT)), sharedWith)
            assertNull(viewModel.shown.refusal)
        }

    @Test
    fun `two refusing groups are counted`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            slowModes.slowModes[OTHER_GROUP] = slow
            val viewModel = sharing(files(11))
            pick(viewModel, GROUP_CHAT, OTHER_GROUP)

            send(viewModel, ShareEvent.Send)

            val expected = UiText.plural(R.plurals.forward_slow_mode_chats, 2, 2)
            assertRefused(viewModel, expected, setOf(GROUP_CHAT, OTHER_GROUP))
        }

    @Test
    fun `removing the comment takes the refusal away, and the send then goes`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)
            comment(viewModel, "Look")
            send(viewModel, ShareEvent.Send)

            comment(viewModel, "")

            assertNull(viewModel.shown.refusal)
            assertEquals(emptyList<List<Long>>(), sharedWith)
            send(viewModel, ShareEvent.Send)
            assertEquals(listOf(listOf(PRIVATE_CHAT, GROUP_CHAT)), sharedWith)
        }

    @Test
    fun `unticking the group takes the refusal away, and the send then goes to the others`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing(files(11))
            pick(viewModel, ME, PRIVATE_CHAT, GROUP_CHAT)
            send(viewModel, ShareEvent.Send)

            pick(viewModel, GROUP_CHAT)

            assertNull(viewModel.shown.refusal)
            assertEquals(emptyList<List<Long>>(), sharedWith)
            send(viewModel, ShareEvent.Send)
            assertEquals(listOf(listOf(ME, PRIVATE_CHAT)), sharedWith)
        }

    @Test
    fun `a passed check clears the sheet to close, which then sends without asking again`() =
        runViewModelTest {
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.CheckSend)

            assertTrue(viewModel.shown.isCleared)
            assertNull(viewModel.closed.value)
            assertEquals(emptyList<List<Long>>(), sharedWith)

            send(viewModel, ShareEvent.Send)

            assertEquals(listOf(PRIVATE_CHAT, GROUP_CHAT), slowModes.asked)
            assertEquals(listOf(listOf(PRIVATE_CHAT, GROUP_CHAT)), sharedWith)
        }

    @Test
    fun `one chat that only opens is not checked`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing(files(11))
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ShareEvent.CheckSend)
            assertTrue(viewModel.shown.isCleared)
            send(viewModel, ShareEvent.Send)

            assertEquals(emptyList<Long>(), slowModes.asked)
            assertEquals(ShareClose.OpenChat(GROUP_CHAT), viewModel.closed.value)
            assertEquals(emptyList<List<Long>>(), sharedWith)
        }

    @Test
    fun `a story with a comment to one slow mode group is refused`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = slow
            val viewModel = sharing(SharedContent(story = SharedStory(posterChatId = PRIVATE_CHAT, storyId = 3)))
            pick(viewModel, GROUP_CHAT)
            comment(viewModel, "Look")

            send(viewModel, ShareEvent.Send)

            assertRefused(viewModel, oneAtATime, setOf(GROUP_CHAT), "Look")
        }

    @Test
    fun `a second tap while the check runs does not start another`() =
        runViewModelTest {
            slowModes.unknown += GROUP_CHAT
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.Send)
            advanceTimeBy(LIMIT / 2)
            send(viewModel, ShareEvent.Send, ShareEvent.CheckSend)
            advanceTimeBy(LIMIT)
            runCurrent()

            assertEquals(listOf(PRIVATE_CHAT, GROUP_CHAT), slowModes.asked)
            assertEquals(listOf(listOf(PRIVATE_CHAT, GROUP_CHAT)), sharedWith)
        }

    @Test
    fun `dismissing while the check runs sends nothing`() =
        runViewModelTest {
            slowModes.unknown += GROUP_CHAT
            val viewModel = sharing()
            pick(viewModel, PRIVATE_CHAT, GROUP_CHAT)

            send(viewModel, ShareEvent.Send)
            send(viewModel, ShareEvent.Dismiss)
            advanceTimeBy(LIMIT)
            runCurrent()

            assertEquals(emptyList<List<Long>>(), sharedWith)
        }

    /** Records each share. */
    private class FakeShareRepository : ShareRepository {
        val calls = mutableListOf<Triple<List<Long>, SharedContent, String>>()

        override suspend fun share(
            chatIds: List<Long>,
            content: SharedContent,
            comment: FormattedText,
        ): ShareResult {
            calls += Triple(chatIds, content, comment.text)
            return ShareResult(sent = chatIds.size, failed = 0)
        }
    }

    private companion object {
        const val OTHER_GROUP = -600L
        const val OTHER_BASIC_GROUP = 60L
        const val LIMIT = 1_500L
    }
}
