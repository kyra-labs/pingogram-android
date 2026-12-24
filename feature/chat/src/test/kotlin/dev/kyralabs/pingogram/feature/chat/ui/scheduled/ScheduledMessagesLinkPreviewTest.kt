package dev.kyralabs.pingogram.feature.chat.ui.scheduled

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageSchedule
import dev.kyralabs.pingogram.core.domain.model.ScheduledMessage
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.NOW
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.outgoing
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeScheduledMessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.chat.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeWallClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.Locale

/** An edit of a scheduled message keeps what its sender chose for the link preview. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduledMessagesLinkPreviewTest {
    private val chats = FakeChatRepository()
    private val users = FakeUserRepository().apply { myUserId.value = ME }
    private val scheduled = FakeScheduledMessageRepository()
    private val actions = FakeMessageActionRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        chats.setChats(chat(PRIVATE_CHAT, title = "Ada Lovelace"))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): ScheduledMessagesViewModel {
        val viewModel =
            ScheduledMessagesViewModel(
                chatId = PRIVATE_CHAT,
                savedState = SavedStateHandle(),
                repository = scheduled,
                chatRepository = chats,
                userRepository = users,
                messageRepository = FakeMessageRepository(),
                actionRepository = actions,
                clock = FakeWallClock(NOW),
                timePatterns = FakeTimePatterns(),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    @Test
    fun `saving an edit of a message whose preview was removed keeps it removed`() =
        runTest {
            val disabled = LinkPreviewOptions(isDisabled = true)
            val content = MessageContent.Text(text("Later"), linkPreview = null, linkPreviewOptions = disabled)
            val message = outgoing(11, date = Instant.EPOCH).copy(content = content)
            scheduled.setScheduled(PRIVATE_CHAT, ScheduledMessage(message, MessageSchedule.At(NOW.epochSecond + 60)))
            val viewModel = viewModel()

            viewModel.onEvent(ScheduledEvent.Act(11, ScheduledAction.Edit))
            viewModel.composerText.setContent(text("Later, edited"))
            viewModel.onEvent(ScheduledEvent.SaveEdit)
            runCurrent()

            assertEquals(listOf<LinkPreviewOptions?>(disabled), actions.editPreviews)
        }
}
