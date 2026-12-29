package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.InlineResult
import dev.kyralabs.pingogram.core.domain.model.PreparedInlineMessage
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.model.SwitchInlineTarget
import dev.kyralabs.pingogram.core.domain.usecase.CheckSlowMode
import dev.kyralabs.pingogram.core.navigation.PreparedMessageRoute
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.durationUiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.BASIC_GROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.basicGroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.groupChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.bots.PreparedMessageClose
import dev.kyralabs.pingogram.feature.chat.ui.bots.PreparedMessageViewModel
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * The prepared message sheet's Send into a group with slow mode (`REQUIREMENTS.md` FR-C6): while the user has to
 * wait, nothing is sent and the sheet stays open and says why.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PreparedMessageSlowModeTest : ChatViewModelHarness() {
    private val time = TestTimeSource()

    private fun waiting() = SlowMode(delaySeconds = 30, sendAllowedAt = time.markNow() + 30.seconds)

    /** The sheet, its message read, with the group picked. */
    private fun TestScope.picked(): PreparedMessageViewModel {
        users.setUsers(user(ME), user(ADA))
        chats.mainList.value = listOf(chat(ADA, title = "Ada"), groupChat)
        groups.basicGroupMap.value = mapOf(BASIC_GROUP_ID to basicGroup(3))
        val anyChat = SwitchInlineTarget.ChosenChat(users = true, bots = true, groups = true, channels = true)
        inlineBots.onPrepared = { _, _ -> Outcome.Success(PreparedInlineMessage(QUERY_ID, ARTICLE, anyChat)) }
        val viewModel =
            PreparedMessageViewModel(
                route = PreparedMessageRoute(BOT, "msg-1"),
                inlineBots = inlineBots,
                chats = chats,
                search = search,
                users = users,
                groups = groups,
                dispatcher = StandardTestDispatcher(testScheduler),
                targetPreferences = TargetPreferences(slowMode = CheckSlowMode(slowModes)),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.sheet.collect {} }
        runCurrent()
        send(viewModel, ShareEvent.ToggleTarget(GROUP_CHAT))
        return viewModel
    }

    private fun TestScope.send(
        viewModel: PreparedMessageViewModel,
        event: ShareEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    private fun sentTo() = inlineBots.sent.map { it.chatId }

    private val refusal = UiText.resource(R.string.forward_slow_mode_wait, UiText.Plain("Group"), durationUiText(30))

    @Test
    fun `Send during a slow mode wait sends nothing, keeps the sheet open and says why`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = waiting()
            val viewModel = picked()

            send(viewModel, ShareEvent.CheckSend)

            assertTrue(inlineBots.sent.isEmpty())
            assertNull(viewModel.closed.value)
            assertFalse(viewModel.sheet.value.isCleared)
            assertEquals(refusal, viewModel.sheet.value.refusal)
            assertEquals(GROUP_CHAT, viewModel.sheet.value.selectedId)
        }

    @Test
    fun `slow mode with no wait running lets the one message through`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = SlowMode(delaySeconds = 30, sendAllowedAt = null)
            val viewModel = picked()

            send(viewModel, ShareEvent.CheckSend)
            val cleared = viewModel.sheet.value.isCleared to sentTo()
            send(viewModel, ShareEvent.Send)

            assertEquals(true to emptyList<Long>(), cleared)
            assertEquals(listOf(GROUP_CHAT), slowModes.asked)
            assertEquals(listOf(GROUP_CHAT), sentTo())
            assertEquals(PreparedMessageClose.Sent, viewModel.closed.value)
        }

    @Test
    fun `picking another chat takes the refusal away`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = waiting()
            val viewModel = picked()
            send(viewModel, ShareEvent.CheckSend)

            send(viewModel, ShareEvent.ToggleTarget(ADA))

            assertNull(viewModel.sheet.value.refusal)
            assertTrue(inlineBots.sent.isEmpty())
        }

    @Test
    fun `once the wait is over, Send goes through`() =
        runViewModelTest {
            slowModes.slowModes[GROUP_CHAT] = waiting()
            val viewModel = picked()
            send(viewModel, ShareEvent.CheckSend)
            time += 30.seconds

            send(viewModel, ShareEvent.CheckSend)
            val cleared = viewModel.sheet.value.isCleared
            send(viewModel, ShareEvent.Send)

            assertTrue(cleared)
            assertEquals(listOf(GROUP_CHAT), sentTo())
            assertEquals(PreparedMessageClose.Sent, viewModel.closed.value)
        }

    private companion object {
        const val BOT = 40L
        const val QUERY_ID = 77L
        val ARTICLE = InlineResult.Article("ar", "", "Pizza", "Order shared", null)
    }
}
