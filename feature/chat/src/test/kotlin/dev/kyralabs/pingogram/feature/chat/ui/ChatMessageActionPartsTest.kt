package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.TextFindings
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerLinkPreview
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerMode
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [ChatMessageActionParts] on the harness's fakes: the message actions' parts over the shared [ChatPartContext]. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatMessageActionPartsTest : ChatViewModelHarness() {
    private val effects = mutableListOf<ChatEffect>()
    private val repliedElsewhere = mutableListOf<Long>()
    private val shown = history(message(MESSAGE))

    private fun TestScope.composer() =
        ChatComposer(
            chatId = PRIVATE_CHAT,
            repository = messages,
            actions = messageActions,
            savedState = savedState,
            scope = backgroundScope,
            drafts = emptyFlow(),
            messageOf = { null },
            onEffect = { effects += it },
            log = { logged += it },
            previews = ComposerLinkPreview(PRIVATE_CHAT, null, backgroundScope, savedState, flowOf(true)),
        )

    private fun TestScope.actionParts(composer: ChatComposer = composer()): ChatMessageActionParts =
        ChatMessageActionParts(
            parts =
                ChatPartContext(
                    chatId = PRIVATE_CHAT,
                    savedState = savedState,
                    scope = backgroundScope,
                    onEffect = { effects += it },
                    history = MutableSharedFlow<ChatHistory>(replay = 1),
                    messageOf = { id -> shown.messages.firstOrNull { it.id == id } },
                ),
            repositories = ConversationRepositories(users, chats, search, groups, messages, attachments),
            sources = MessageActionSources(messageActions, files, sharedStorage, TargetPreferences()),
            conversation =
                MessageActionConversation(
                    composer = composer,
                    current = { ActionContext(chat(), shown, ME, canWrite = true) },
                    history = { shown },
                    inThread = false,
                    onReplyElsewhere = { repliedElsewhere += it },
                ),
            features =
                MessageActionFeatures(
                    translationAction = { emptyList() },
                    findInText = { TextFindings.None },
                    onRetractVote = {},
                    onStopPoll = {},
                    sentAt = { UiText.Plain("Today at 9:41 AM") },
                ),
            dispatcher = StandardTestDispatcher(testScheduler),
        ).also { runCurrent() }

    @Test
    fun `a message selected from its actions starts selection mode in the conversation's saved state`() =
        runTest {
            actionParts().selectionEvents.onEvent(SelectionEvent.Select(MESSAGE))
            runCurrent()

            val selection = actionParts().selection.state(flowOf(shown)).first()
            assertEquals(setOf(MESSAGE), selection?.messageIds)
        }

    @Test
    fun `a reply from the actions goes to the conversation's composer`() =
        runTest {
            val composer = composer()

            actionParts(composer).messageActions.reply(MESSAGE)
            runCurrent()

            assertEquals(ComposerMode.Replying(ReplyTarget(MESSAGE)), composer.mode.value)
            assertEquals(listOf(ChatEffect.FocusComposer), effects)
        }

    @Test
    fun `a reply in another chat from the actions goes where the conversation sends it`() =
        runTest {
            val allowed = FakeMessageActionRepository.ALL_ALLOWED.copy(canBeRepliedInAnotherChat = true)
            messageActions.onProperties = { Outcome.Success(allowed) }

            actionParts().messageActions.replyElsewhere(MESSAGE)
            runCurrent()

            assertEquals(listOf(MESSAGE), repliedElsewhere)
        }

    private companion object {
        const val MESSAGE = 7L
    }
}
