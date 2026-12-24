package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.BotButtonStyle
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.InlineKeyboardButton
import dev.kyralabs.pingogram.core.domain.model.InlineKeyboardButtonType
import dev.kyralabs.pingogram.core.domain.model.KeyboardButton
import dev.kyralabs.pingogram.core.domain.model.KeyboardButtonType
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.ReplyMarkup
import dev.kyralabs.pingogram.core.domain.model.SwitchInlineTarget
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.BASIC_GROUP_ID
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GRACE
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.GROUP_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.basicGroup
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonPosition
import dev.kyralabs.pingogram.feature.chat.ui.forward.ChatTargets
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardTarget
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/**
 * The sheets of a conversation that pick chats or people, besides the forward sheet: none offers a locked chat that
 * is not open (`docs/adr/0029-locked-chats.md`), and all follow the chats shown first and the names given on this
 * phone. The sheet of people gets its locked chat from the contacts alone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LockedChatsInPickersTest : ChatViewModelHarness() {
    /** A sheet, the chat the tests lock ([locked]) and one they do not ([other]), both of which it can offer. */
    enum class Picker(
        val locked: Long,
        val other: Long,
    ) {
        SwitchInline(ADA, GRACE),
        ReplyElsewhere(ADA, GRACE),
        KeyboardChats(GROUP_CHAT, OTHER_GROUP),
        KeyboardUsers(ADA, GRACE),
    }

    @ParameterizedTest
    @EnumSource
    fun `a locked chat is not offered, in the list or by a search, until it is open`(picker: Picker) =
        runViewModelTest {
            chatLock.lock(setOf(picker.locked))
            val viewModel = open(picker)
            assertEquals(listOf(picker.other), viewModel.offered(picker))
            search(viewModel, picker, "chat")
            assertEquals(listOf(picker.other), viewModel.offered(picker))

            chatLock.setUnlocked(true)
            runCurrent()
            assertEquals(listOf(picker.other, picker.locked), viewModel.offered(picker))
            search(viewModel, picker, "")
            assertEquals(listOf(picker.other, picker.locked), viewModel.offered(picker))

            chatLock.setUnlocked(false)
            runCurrent()
            assertEquals(listOf(picker.other), viewModel.offered(picker))
        }

    @ParameterizedTest
    @EnumSource
    fun `nothing is offered until the locked chats are known`(picker: Picker) =
        runViewModelTest {
            chatLock = FakeChatLockRepository(locked = setOf(picker.locked), known = false)
            val viewModel = open(picker)
            assertNull(viewModel.offered(picker))

            chatLock.lock(setOf(picker.locked))
            runCurrent()

            assertEquals(listOf(picker.other), viewModel.offered(picker))
        }

    @ParameterizedTest
    @EnumSource
    fun `the chats shown first come first, and a chat has its name on this phone`(picker: Picker) =
        runViewModelTest {
            shownFirst.ids.value = persistentListOf(picker.locked)
            localNames.names.value = persistentMapOf(picker.locked to "Ally")

            val viewModel = open(picker)

            assertEquals(listOf(picker.locked, picker.other), viewModel.offered(picker))
            assertEquals(UiText.Plain("Ally"), viewModel.targets(picker)?.first { it.chatId == picker.locked }?.title)
        }

    /** The conversation with a bot whose message has the button that opens [picker], with that sheet open. */
    private fun TestScope.open(picker: Picker): ChatViewModel {
        val bot = user(BOT, type = UserType.Bot).copy(usernames = persistentListOf("pollbot"))
        users.setUsers(user(ME), bot, user(ADA), user(GRACE))
        groups.basicGroupMap.value = mapOf(BASIC_GROUP_ID to basicGroup(3))
        val locked = chatOf(picker.locked)
        val other = chatOf(picker.other)
        chats.setChats(chat(id = BOT).copy(replyMarkupMessageId = MESSAGE), locked, other)
        val listed = if (picker == Picker.KeyboardUsers) listOf(other) else listOf(other, locked)
        chats.mainList.value = listed
        search.onSearchChats = { flowOf(Outcome.Success(listed.toImmutableList())) }
        search.contactChats = listOf(locked)
        messageActions.onProperties = {
            Outcome.Success(FakeMessageActionRepository.ALL_ALLOWED.copy(canBeRepliedInAnotherChat = true))
        }
        val message = message(MESSAGE, BOT, sender = MessageSender.User(BOT)).copy(replyMarkup = markupOf(picker))
        messages.setHistory(BOT, history(message))

        val viewModel = viewModel(BOT)
        val screen = UnconfinedTestDispatcher(testScheduler)
        backgroundScope.launch(screen) { viewModel.botReply.collect {} }
        backgroundScope.launch(screen) { viewModel.switchInlineSheet.collect {} }
        backgroundScope.launch(screen) { viewModel.replyChatsSheet.collect {} }
        backgroundScope.launch(screen) { viewModel.keyboardShareSheet.collect {} }
        runCurrent()
        val button = BotButtonPosition(0, 0)
        send(
            viewModel,
            when (picker) {
                Picker.SwitchInline -> BotButtonEvent.Press(MESSAGE, button)
                Picker.ReplyElsewhere -> ReplyEvent.ReplyElsewhere(MESSAGE)
                Picker.KeyboardChats, Picker.KeyboardUsers -> BotKeyboardEvent.Press(MESSAGE, button)
            },
        )
        return viewModel
    }

    private fun chatOf(id: Long): Chat =
        if (id < 0) chat(id = id, type = ChatType.BasicGroup(BASIC_GROUP_ID)) else chat(id = id)

    private fun markupOf(picker: Picker): ReplyMarkup? =
        when (picker) {
            Picker.SwitchInline -> {
                val people = SwitchInlineTarget.ChosenChat(users = true, bots = false, groups = false, channels = false)
                val type = InlineKeyboardButtonType.SwitchInline("q", people)
                ReplyMarkup.InlineKeyboard(
                    persistentListOf(persistentListOf(InlineKeyboardButton("Share", BotButtonStyle.Default, type))),
                )
            }

            Picker.ReplyElsewhere -> {
                null
            }

            Picker.KeyboardChats -> {
                keyboard(GROUP)
            }

            Picker.KeyboardUsers -> {
                keyboard(PEOPLE)
            }
        }

    private fun keyboard(request: KeyboardButtonType) =
        ReplyMarkup.ShowKeyboard(
            rows = persistentListOf(persistentListOf(KeyboardButton("Choose", BotButtonStyle.Default, request))),
            resize = false,
            oneTime = false,
            persistent = false,
            personal = false,
            placeholder = "",
        )

    /** Types [query] into the search field of [picker], and waits until it is searched. */
    private fun TestScope.search(
        viewModel: ChatViewModel,
        picker: Picker,
        query: String,
    ) {
        send(
            viewModel,
            when (picker) {
                Picker.SwitchInline -> BotButtonEvent.SearchChats(query)
                Picker.ReplyElsewhere -> ReplyEvent.SearchChats(query)
                Picker.KeyboardChats, Picker.KeyboardUsers -> BotKeyboardEvent.SearchTargets(query)
            },
        )
        advanceTimeBy(ChatTargets.DEBOUNCE_MILLIS + 1)
        runCurrent()
    }

    private fun ChatViewModel.targets(picker: Picker): List<ForwardTarget>? =
        when (picker) {
            Picker.SwitchInline -> switchInlineSheet.value?.targets
            Picker.ReplyElsewhere -> replyChatsSheet.value?.targets
            Picker.KeyboardChats, Picker.KeyboardUsers -> keyboardShareSheet.value?.targets
        }

    /** The two chats of [picker] that it offers now, in its order; null while its sheet is closed. */
    private fun ChatViewModel.offered(picker: Picker): List<Long>? =
        targets(picker)?.map { it.chatId }?.filter { it == picker.locked || it == picker.other }

    private companion object {
        const val BOT = 500L
        const val OTHER_GROUP = -101L
        const val MESSAGE = 40L

        val GROUP =
            KeyboardButtonType.RequestChat(
                id = 6,
                isChannel = false,
                isForum = null,
                hasUsername = null,
                isCreated = false,
                userRights = null,
                botRights = null,
                botIsMember = false,
                requestTitle = true,
                requestUsername = false,
                requestPhoto = false,
            )

        val PEOPLE =
            KeyboardButtonType.RequestUsers(
                id = 4,
                isBot = false,
                isPremium = null,
                maxQuantity = 1,
                requestName = true,
                requestUsername = false,
                requestPhoto = false,
            )
    }
}
