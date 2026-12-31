package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.testing.FakePlaybackSettingsRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.NOW
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import dev.kyralabs.pingogram.feature.chat.ui.FakeAudioPlayer
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeFileRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeMessageThreadRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakePinnedMessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakePlaybackAccount
import dev.kyralabs.pingogram.feature.chat.ui.FakePlaybackControls
import dev.kyralabs.pingogram.feature.chat.ui.FakePollRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeSearchRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeSharedMediaRepository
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

/** "Update Pingogram" below a pin that [PinnedMessagesViewModel]'s page cannot show, as in the conversation. */
@OptIn(ExperimentalCoroutinesApi::class)
class PinnedUpdateLinkTest {
    private val pinned = FakePinnedMessageRepository()
    private val chats = FakeChatRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        chats.setChats(chat(PRIVATE_CHAT))
        pinned.setPinned(PRIVATE_CHAT, message(1, date = NOW, content = MessageContent.Unsupported))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a build with the updater offers it, but not one from a store`() =
        runTest {
            assertTrue(showsUpdateLink(AppInfo("1.0", holdsUpdater = true)))
            assertFalse(showsUpdateLink(AppInfo("1.0", installer = "com.android.vending", holdsUpdater = true)))
        }

    @Test
    fun `a build without the updater leaves it out`() =
        runTest {
            assertFalse(showsUpdateLink(AppInfo("1.0", holdsUpdater = false)))
        }

    /** Whether the page, once it shows its pin, offers the update link in a build that [appInfo] describes. */
    private fun TestScope.showsUpdateLink(appInfo: AppInfo): Boolean {
        val messages = FakeMessageRepository()
        val files = FakeFileRepository()
        val viewModel =
            PinnedMessagesViewModel(
                chatId = PRIVATE_CHAT,
                topic = null,
                savedState = SavedStateHandle(),
                repository = pinned,
                chatRepository = chats,
                userRepository = FakeUserRepository(),
                messageRepository = messages,
                fileRepository = files,
                chatPlayback =
                    ChatPlayback(
                        FakeAudioPlayer(),
                        FakePlaybackControls(),
                        FakePlaybackAccount(files, FakeSharedMediaRepository(messages)).account,
                        FakePlaybackSettingsRepository(),
                    ) {},
                searchRepository = FakeSearchRepository(),
                threadRepository = FakeMessageThreadRepository(),
                pollRepository = FakePollRepository(),
                actions = FakeMessageActionRepository(),
                jumps = PinnedJumps(),
                clock = FakeWallClock(NOW),
                timePatterns = FakeTimePatterns(),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
                appInfo = appInfo,
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        val state = viewModel.uiState.value
        assertTrue(state.content is PinnedPageContent.Content, "the page shows its pin")
        return state.showsUpdateLink
    }
}
