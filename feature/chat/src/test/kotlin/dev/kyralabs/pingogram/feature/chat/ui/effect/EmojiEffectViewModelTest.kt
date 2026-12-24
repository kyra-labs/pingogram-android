package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.lifecycle.viewModelScope
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatAction
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.testing.FakeEmojiEffectRepository
import dev.kyralabs.pingogram.core.testing.FakeTypingStatusRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatActionRepository
import dev.kyralabs.pingogram.feature.chat.ui.FakeChatRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** What the conversation asks TDLib for its big emoji's effects (`REQUIREMENTS.md` FR-X32). */
@OptIn(ExperimentalCoroutinesApi::class)
class EmojiEffectViewModelTest {
    private val effects = FakeEmojiEffectRepository()
    private val chats = FakeChatRepository()
    private val actions = FakeChatActionRepository()
    private val typingStatus = FakeTypingStatusRepository()
    private val created = mutableListOf<EmojiEffectViewModel>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun viewModel(chatId: Long = CHAT) =
        EmojiEffectViewModel(chatId, effects, chats, actions, typingStatus).also { created += it }

    @Test
    fun `only a private chat has effects, known from the first frame`() =
        runTest {
            chats.setChats(
                ChatFixtures.chat(CHAT, type = ChatType.Private(CHAT)),
                ChatFixtures.chat(SECRET, type = ChatType.Secret(secretChatId = 1, userId = CHAT)),
                ChatFixtures.chat(GROUP, type = ChatType.BasicGroup(basicGroupId = 1)),
            )

            val private = listOf(CHAT, SECRET, GROUP, UNKNOWN).map { viewModel(it).isPrivate.value }

            assertEquals(listOf(true, false, false, false), private)
        }

    @Test
    fun `a tap gives its effect, and none for a 404 or a failure`() =
        runTest {
            val viewModel = viewModel()

            effects.answer = { EmojiEffectScreen.WITH_EFFECT }
            assertEquals(EmojiEffectScreen.EFFECT, viewModel.tap(MESSAGE))
            effects.answer = { EmojiEffectScreen.NONE }
            assertNull(viewModel.tap(MESSAGE))
            effects.answer = { Outcome.Failure(DomainError.NotFound) }
            assertNull(viewModel.tap(MESSAGE))

            assertEquals(List(3) { CHAT to MESSAGE }, effects.tapped)
        }

    @Test
    fun `only the taps in this chat come through`() =
        runTest {
            val viewModel = viewModel()
            val taps = mutableListOf<EmojiEffectTap>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.taps.collect(taps::add) }

            val here = EmojiEffectTap(CHAT, MESSAGE, EmojiEffectScreen.EFFECT)
            effects.tapByOther(here.copy(chatId = GROUP))
            effects.tapByOther(here)
            runCurrent()

            assertEquals(listOf(here), taps)
        }

    @Test
    fun `tells the chat that the user watches, unless typing status is off`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onWatching("🎉")
            runCurrent()
            typingStatus.enabled.value = false
            viewModel.onWatching("👍")
            runCurrent()

            assertEquals(listOf(Triple(CHAT, null, ChatAction.WatchingAnimations("🎉"))), actions.sent)
        }

    private companion object {
        const val CHAT = 5L
        const val SECRET = 6L
        const val GROUP = -100L
        const val UNKNOWN = 7L
        const val MESSAGE = 70L
    }
}
