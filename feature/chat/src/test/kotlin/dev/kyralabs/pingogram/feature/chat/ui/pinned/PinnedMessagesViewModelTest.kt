package dev.kyralabs.pingogram.feature.chat.ui.pinned

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.InteractionInfo
import dev.kyralabs.pingogram.core.domain.model.Location
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.PollVoter
import dev.kyralabs.pingogram.core.domain.model.PollVoters
import dev.kyralabs.pingogram.core.domain.model.Reaction
import dev.kyralabs.pingogram.core.domain.model.ReactionType
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.domain.model.UsernameOwner
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute
import dev.kyralabs.pingogram.core.testing.FakePlaybackSettingsRepository
import dev.kyralabs.pingogram.core.ui.text.MentionTarget
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.CHANNEL_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.NOW
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.channelChat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.replyTo
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.user
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlayback
import dev.kyralabs.pingogram.feature.chat.ui.ChatPollsTest.Companion.poll
import dev.kyralabs.pingogram.feature.chat.ui.ChatPollsTest.Companion.publicResults
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModel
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
import dev.kyralabs.pingogram.feature.chat.ui.ForwardSource
import dev.kyralabs.pingogram.feature.chat.ui.GroupPosition
import dev.kyralabs.pingogram.feature.chat.ui.MessageAction
import dev.kyralabs.pingogram.feature.chat.ui.PollEvent
import dev.kyralabs.pingogram.feature.chat.ui.ReactionLabel
import dev.kyralabs.pingogram.feature.chat.ui.ReplyEvent
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.eventFor
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.Locale

/**
 * The pinned messages page of [PinnedMessagesViewModel] (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"): the
 * conversation's bubbles under their days with the messages they reply to, Telegram's total and the older pages, the
 * search, the states, each action with its errors, the jump handed to the conversation, and what survives process
 * death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PinnedMessagesViewModelTest {
    private val chats = FakeChatRepository()
    private val users = FakeUserRepository().apply { myUserId.value = ME }
    private val pinned = FakePinnedMessageRepository()
    private val messages = FakeMessageRepository()
    private val files = FakeFileRepository()
    private val player = FakeAudioPlayer()
    private val controls = FakePlaybackControls()
    private val chatPlayback =
        ChatPlayback(
            player,
            controls,
            FakePlaybackAccount(files, FakeSharedMediaRepository(messages)).account,
            FakePlaybackSettingsRepository(),
        ) {}
    private val search = FakeSearchRepository()
    private val polls = FakePollRepository()
    private val threads = FakeMessageThreadRepository()
    private val actions = FakeMessageActionRepository()
    private val jumps = PinnedJumps()
    private val clock = FakeWallClock(NOW)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        chats.setChats(chat(PRIVATE_CHAT, title = "Pingogram Beta"))
        users.setUsers(user(ADA, firstName = "Ada", lastName = "Lovelace"), user(ME, firstName = "Me"))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        savedState: SavedStateHandle = SavedStateHandle(),
        topic: MessageTopic? = null,
    ): PinnedMessagesViewModel {
        val viewModel =
            PinnedMessagesViewModel(
                chatId = PRIVATE_CHAT,
                topic = topic,
                savedState = savedState,
                repository = pinned,
                chatRepository = chats,
                userRepository = users,
                messageRepository = messages,
                fileRepository = files,
                chatPlayback = chatPlayback,
                searchRepository = search,
                threadRepository = threads,
                pollRepository = polls,
                actions = actions,
                jumps = jumps,
                clock = clock,
                timePatterns = FakeTimePatterns(),
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.transfers.fileStates.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.effectsOf(viewModel: PinnedMessagesViewModel): List<PinnedPageEffect> {
        val effects = mutableListOf<PinnedPageEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.collect(effects::add) }
        return effects
    }

    private fun TestScope.send(
        viewModel: PinnedMessagesViewModel,
        event: PinnedPageEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    private val PinnedMessagesViewModel.items: List<ChatItem>
        get() = (uiState.value.content as PinnedPageContent.Content).items

    private val PinnedMessagesViewModel.bubbles: List<ChatItem.Bubble>
        get() = items.filterIsInstance<ChatItem.Bubble>()

    private val PinnedMessagesViewModel.ids: List<Long>
        get() = bubbles.map { it.id }

    /** Three pins: a text this month, a link this month, a text in the month before. */
    private fun pinThree() {
        pinned.setPinned(
            PRIVATE_CHAT,
            text(3, "Release notes for 2.2.0", NOW).copy(isPinned = true),
            link(2, "Testing guide https://github.com", NOW.minus(Duration.ofDays(2))).copy(isPinned = true),
            text(1, "Welcome to the beta", NOW.minus(Duration.ofDays(40))).copy(isPinned = true),
        )
    }

    @Test
    fun `a pin another chat sent, as a linked channel's post, is named by that chat's title`() =
        runTest {
            chats.setChats(chat(PRIVATE_CHAT, title = "Pingogram Beta"), channelChat)
            pinned.setPinned(PRIVATE_CHAT, message(1, sender = MessageSender.Chat(CHANNEL_CHAT)))

            val viewModel = viewModel()

            assertEquals(UiText.Plain("Channel"), viewModel.bubbles.single().sender)
            // Names and photos: profiles, which no one going online changes.
            assertEquals(0, users.wholeMapCollections)
        }

    @Test
    fun `shows the pins newest first as the conversation's bubbles, each its own group, under their days`() =
        runTest {
            pinThree()

            val viewModel = viewModel()

            val state = viewModel.uiState.value
            assertEquals("Pingogram Beta", state.chatTitle)
            assertEquals(3, state.total)
            assertTrue(state.reachedOldest)
            assertEquals(
                listOf("3", "date", "2", "date", "1", "date"),
                viewModel.items.map { if (it is ChatItem.Bubble) "${it.id}" else "date" },
            )
            assertTrue(viewModel.bubbles.all { it.position == GroupPosition.Single })
            assertEquals(UiText.Plain("Ada Lovelace"), viewModel.bubbles.first().sender)
            assertEquals(
                "Release notes for 2.2.0",
                viewModel.bubbles
                    .first()
                    .text.text,
            )
        }

    @Test
    fun `a pin's reply quotes the replied message, fetched once where it is not a pin, and tapped spoilers show`() =
        runTest {
            val replied = text(9, "The plan for the beta", NOW.minus(Duration.ofDays(3)))
            messages.onRepliedMessage = { _, _ -> Outcome.Success(replied) }
            pinned.setPinned(PRIVATE_CHAT, message(3, replyTo = replyTo(9)))

            val viewModel = viewModel()

            assertEquals(listOf(PRIVATE_CHAT to 3L), messages.repliedRequests)
            assertEquals(
                9L,
                viewModel.bubbles
                    .single()
                    .reply
                    ?.messageId,
            )
            assertFalse(viewModel.bubbles.single().spoilersRevealed)

            send(viewModel, PinnedPageEvent.RevealSpoilers(3))

            assertTrue(viewModel.bubbles.single().spoilersRevealed)
        }

    @Test
    fun `counts Telegram's total, numbers the pins from it, and asks for older ones while some are left`() =
        runTest {
            pinThree()
            pinned.pageTotal.value = 23
            val viewModel = viewModel()

            val state = viewModel.uiState.value
            assertEquals(23, state.total)
            assertFalse(state.reachedOldest)

            send(viewModel, PinnedPageEvent.LoadOlder)
            assertEquals(1, pinned.olderRequests)

            pinned.pageTotal.value = null
            runCurrent()
            assertTrue(viewModel.uiState.value.reachedOldest)
        }

    @Test
    fun `searches the pins on the device, which survives process death, and closing it shows them all again`() =
        runTest {
            pinThree()
            val savedState = SavedStateHandle()
            val viewModel = viewModel(savedState)

            send(viewModel, PinnedPageEvent.OpenSearch)
            send(viewModel, PinnedPageEvent.Search("beta welcome"))
            assertEquals(listOf(1L), viewModel.ids)
            assertEquals(listOf(1L), viewModel(savedState).ids)

            send(viewModel, PinnedPageEvent.Search("nothing like this"))
            assertEquals(PinnedPageContent.Empty(filtered = true), viewModel.uiState.value.content)

            send(viewModel, PinnedPageEvent.CloseSearch)
            assertEquals(listOf(3L, 2L, 1L), viewModel.ids)
            assertFalse(viewModel.uiState.value.searching)
        }

    @Test
    fun `without pins shows the empty state, and a failed load its error, which retry loads again`() =
        runTest {
            pinned.loadError.value = DomainError.Network
            val viewModel = viewModel()
            assertEquals(PinnedPageContent.Error(DomainError.Network), viewModel.uiState.value.content)

            pinned.loadError.value = null
            send(viewModel, PinnedPageEvent.Retry)

            assertEquals(PinnedPageContent.Empty(filtered = false), viewModel.uiState.value.content)
        }

    @Test
    fun `jump hands the message to the conversation of the chat and topic, and leaves`() =
        runTest {
            pinThree()
            val topic = MessageTopic.Forum(7)
            val viewModel = viewModel(topic = topic)
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.Jump(2))

            assertEquals(listOf(PinnedPageEffect.Leave), effects)
            assertEquals(2L, jumps.take(PRIVATE_CHAT, topic)?.messageId)
        }

    @Test
    fun `a tapped photo, video or GIF opens in the media viewer, and the page stays`() =
        runTest {
            pinThree()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.OpenMedia(2))

            assertEquals(listOf(PinnedPageEffect.OpenMedia(PRIVATE_CHAT, 2)), effects)
            assertEquals(null, jumps.take(PRIVATE_CHAT, null))
        }

    @Test
    fun `a pinned document downloads and stops, and a failed request says why`() =
        runTest {
            val document = ContentPreviewData.document("report", "application/pdf")
            val fileId = document.document.file.id
            pinned.setPinned(PRIVATE_CHAT, message(1, date = NOW, content = document))
            files.onCancel = { Outcome.Failure(DomainError.NotFound) }
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.DownloadFile(fileId))
            send(viewModel, PinnedPageEvent.CancelDownload(fileId))

            assertEquals(listOf("downloadFromMessage:$fileId:1", "pause:$fileId"), files.calls)
            assertEquals(listOf(PinnedPageEffect.ShowError(DomainError.NotFound)), effects)
        }

    @Test
    fun `a downloaded pinned document opens in another app, a picture sent as a file in the media viewer`() =
        runTest {
            val document = ContentPreviewData.document("report", "application/pdf").withFile(FILE_REPORT)
            val picture = ContentPreviewData.imageDocument.withFile(FILE_PICTURE)
            val notDownloaded = ContentPreviewData.document("notes", "").withFile(FILE_NOTES)
            pinned.setPinned(
                PRIVATE_CHAT,
                message(3, date = NOW, content = document),
                message(2, date = NOW, content = picture),
                message(1, date = NOW, content = notDownloaded),
            )
            files.setFile(document.document.file.id, FileState.Downloaded(path = "/files/documents/report", size = 4))
            files.setFile(picture.document.file.id, FileState.Downloaded(path = "/files/documents/IMG.jpg", size = 4))
            files.setFile(notDownloaded.document.file.id, FileState.NotDownloaded(size = 4, canBeDownloaded = true))
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.OpenFile(messageId = 3, fileId = document.document.file.id))
            send(viewModel, PinnedPageEvent.OpenFile(messageId = 2, fileId = picture.document.file.id))
            send(viewModel, PinnedPageEvent.OpenFile(messageId = 1, fileId = notDownloaded.document.file.id))

            val opened = ChatEffect.OpenFile("/files/documents/report", "application/pdf")
            assertEquals(
                listOf(PinnedPageEffect.OpenFile(opened), PinnedPageEffect.OpenMedia(PRIVATE_CHAT, 2)),
                effects,
            )
        }

    @Test
    fun `a pinned voice message plays on the page's player, and plays on when the page stops`() =
        runTest {
            val voice =
                ContentPreviewData.voiceNote(isListened = true).let { content ->
                    content.copy(voiceNote = content.voiceNote.copy(file = FileRef(FILE_VOICE, size = 4)))
                }
            pinned.setPinned(PRIVATE_CHAT, message(1, date = NOW, content = voice))
            files.setFile(FILE_VOICE, FileState.Downloaded(path = "/f$FILE_VOICE", size = 4))
            val viewModel = viewModel()

            send(viewModel, PinnedPageEvent.PlayPause(1))

            assertEquals(listOf("play:/f$FILE_VOICE:Speech:0"), player.calls)
            assertEquals(
                1L,
                viewModel.uiState.value.playback
                    ?.messageId,
            )
            assertTrue(
                viewModel.uiState.value.playback
                    ?.playback
                    ?.isPlaying == true,
            )

            send(viewModel, PinnedPageEvent.Stopped)

            assertEquals(listOf("play:/f$FILE_VOICE:Speech:0"), player.calls)
            assertTrue(
                viewModel.uiState.value.playback
                    ?.playback
                    ?.isPlaying == true,
            )
            // Its notification stops it, so its progress no longer ticks.
            controls.listener!!.onStop()
            assertEquals(listOf("stop", "release"), player.calls.takeLast(2))
        }

    @Test
    fun `senders, chats and mentions a pin names open above the page`() =
        runTest {
            pinThree()
            search.onPublicChat = { Outcome.Success(UsernameOwner.Chat(CHANNEL_CHAT)) }
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.OpenProfile(ADA))
            send(viewModel, PinnedPageEvent.OpenChat(CHANNEL_CHAT))
            send(viewModel, PinnedPageEvent.OpenMention(MentionTarget.User(ADA)))
            send(viewModel, PinnedPageEvent.OpenMention(MentionTarget.Username("pingogram_beta")))

            assertEquals(
                listOf(
                    PinnedPageEffect.OpenProfile(ADA),
                    PinnedPageEffect.OpenChat(CHANNEL_CHAT),
                    PinnedPageEffect.OpenProfile(ADA),
                    PinnedPageEffect.OpenChat(CHANNEL_CHAT),
                ),
                effects,
            )
        }

    @Test
    fun `a forward opens its source, another chat at its message, this chat as a jump, a hidden sender a snackbar`() =
        runTest {
            pinThree()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.OpenForwardSource(ForwardSource.Chat(CHANNEL_CHAT, messageId = 9)))
            send(viewModel, PinnedPageEvent.OpenForwardSource(ForwardSource.Hidden))
            send(viewModel, PinnedPageEvent.OpenForwardSource(ForwardSource.Chat(PRIVATE_CHAT, messageId = 2)))

            assertEquals(
                listOf(
                    PinnedPageEffect.OpenMessage(CHANNEL_CHAT, 9),
                    PinnedPageEffect.ForwardSourceHidden,
                    PinnedPageEffect.Leave,
                ),
                effects,
            )
            assertEquals(2L, jumps.take(PRIVATE_CHAT, null)?.messageId)
        }

    @Test
    fun `the menu unpins a message where the user may, and says why it failed`() =
        runTest {
            pinThree()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            assertTrue(viewModel.uiState.value.canUnpin)

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.Unpin(2)))
            assertEquals(listOf("unpin:$PRIVATE_CHAT:2"), actions.calls)

            actions.onAction = { Outcome.Failure(DomainError.Network) }
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.Unpin(1)))
            assertEquals(listOf(PinnedPageEffect.ShowError(DomainError.Network)), effects)
        }

    @Test
    fun `unpin all asks first, then unpins them all, and says it did`() =
        runTest {
            pinThree()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.UnpinAll)
            assertTrue(viewModel.uiState.value.confirmUnpinAll)
            assertEquals(emptyList<Long>(), pinned.unpinnedAll)

            send(viewModel, PinnedPageEvent.ConfirmUnpinAll)

            assertFalse(viewModel.uiState.value.confirmUnpinAll)
            assertEquals(listOf(PRIVATE_CHAT), pinned.unpinnedAll)
            assertEquals(listOf(PinnedPageEffect.UnpinnedAll), effects)
        }

    @Test
    fun `answers checked in a pinned poll show in its bubble, then go out with Vote, and a single answer at once`() =
        runTest {
            pinned.setPinned(
                PRIVATE_CHAT,
                message(2, date = NOW, content = MessageContent.Poll(poll(multiple = true), FormattedText.Empty)),
                message(1, date = NOW, content = MessageContent.Poll(poll(), FormattedText.Empty)),
            )
            val viewModel = viewModel()

            send(viewModel, PinnedPageEvent.Poll(PollEvent.Toggle(2, 3)))
            send(viewModel, PinnedPageEvent.Poll(PollEvent.Toggle(2, 0)))
            val checked = viewModel.bubbles.first { it.id == 2L }.pollChoices
            send(viewModel, PinnedPageEvent.Poll(PollEvent.SubmitVotes(2)))
            send(viewModel, PinnedPageEvent.Poll(PollEvent.Vote(1, 2)))

            assertEquals(persistentSetOf(3, 0), checked)
            assertEquals(listOf(2L to listOf(0, 3), 1L to listOf(2)), polls.votes)
            assertNull(viewModel.bubbles.first { it.id == 2L }.pollChoices)
        }

    @Test
    fun `a pinned poll's voters show in the sheet, and a tapped voter's profile opens above the page`() =
        runTest {
            pinned.setPinned(
                PRIVATE_CHAT,
                message(
                    1,
                    date = NOW,
                    content = MessageContent.Poll(publicResults(summer = 1, autumn = 0), FormattedText.Empty),
                ),
            )
            polls.onVoters = { _, _ ->
                Outcome.Success(
                    PollVoters(1, persistentListOf(PollVoter(MessageSender.User(ADA), date = 1_700_000_000))),
                )
            }
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.votersSheet.collect {} }

            send(viewModel, PinnedPageEvent.Poll(PollEvent.OpenVoters(1)))
            val sheet = viewModel.votersSheet.value
            send(viewModel, PinnedPageEvent.Poll(PollEvent.OpenVoter(MessageSender.User(ADA))))

            assertEquals(
                listOf(listOf(UiText.Plain("Ada Lovelace"))),
                sheet?.sections?.map { section -> section.voters.map { it.name } },
            )
            assertNull(viewModel.votersSheet.value)
            assertEquals(listOf(PinnedPageEffect.OpenProfile(ADA)), effects)
        }

    @Test
    fun `a tapped reaction goes on a pin, the user's own comes off, and a refusal is a snackbar`() =
        runTest {
            val theirs = Reaction(ReactionType.Emoji("👍"), totalCount = 1, isChosen = false)
            val mine = Reaction(ReactionType.Emoji("🎉"), totalCount = 2, isChosen = true)
            val reactions = InteractionInfo(0, 0, null, persistentListOf(theirs, mine))
            pinned.setPinned(PRIVATE_CHAT, text(1, "Welcome to the beta", NOW).copy(interactionInfo = reactions))
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ToggleReaction(1, ReactionLabel.Emoji("👍"))))
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ToggleReaction(1, ReactionLabel.Emoji("🎉"))))
            actions.onAction = { Outcome.Failure(DomainError.Network) }
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ToggleReaction(1, ReactionLabel.Emoji("👍"))))

            assertEquals(
                listOf(
                    "addReaction:$PRIVATE_CHAT:1:Emoji(emoji=👍)",
                    "removeReaction:$PRIVATE_CHAT:1:Emoji(emoji=🎉)",
                    "addReaction:$PRIVATE_CHAT:1:Emoji(emoji=👍)",
                ),
                actions.calls,
            )
            assertEquals(listOf(PinnedPageEffect.ShowError(DomainError.Network)), effects)
        }

    @Test
    fun `a long press opens the conversation's menu on a pin, with Unpin, and its Copy copies`() =
        runTest {
            pinThree()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(3)))
            val sheet = checkNotNull(viewModel.messageActions.value)
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.Copy(3)))

            assertEquals(3L, sheet.messageId)
            assertNotNull(sheet.sentAt)
            assertTrue(MessageAction.Unpin in sheet.actions)
            assertTrue(MessageAction.Pin !in sheet.actions)
            assertNull(viewModel.messageActions.value)
            assertEquals(listOf(PinnedPageEffect.CopyText("Release notes for 2.2.0")), effects)
        }

    @Test
    fun `a pin deleted after the tap opens no menu, before or after the wait for a second tap`() =
        runTest {
            pinThree()
            val answer = CompletableDeferred<Unit>()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val delete = { id: Long ->
                val left =
                    pinned.pins.value
                        .getValue(PRIVATE_CHAT)
                        .filter { it.id != id }
                pinned.setPinned(PRIVATE_CHAT, *left.toTypedArray())
                runCurrent()
            }

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.PrepareMessageActions(3)))
            delete(3)
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(3)))
            assertNull(viewModel.messageActions.value)

            actions.beforeReactions = { answer.await() }
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.PrepareMessageActions(2)))
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(2)))
            delete(2)
            answer.complete(Unit)
            runCurrent()

            assertNull(viewModel.messageActions.value)
            assertEquals(emptyList<PinnedPageEffect>(), effects)
        }

    @Test
    fun `a pin whose text may not be copied opens its menu without selecting or copying`() =
        runTest {
            pinThree()
            actions.onProperties = { Outcome.Success(FakeMessageActionRepository.ALL_ALLOWED.copy(canBeSaved = false)) }
            val viewModel = viewModel()

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(3)))

            val sheet = checkNotNull(viewModel.messageActions.value)
            assertEquals(false, sheet.canCopyText)
            assertTrue(MessageAction.Copy !in sheet.actions)
        }

    @Test
    fun `every action but React closes the pin's menu`() =
        runTest {
            pinThree()
            val staysOpen =
                MessageAction.entries.filter { action ->
                    val viewModel = viewModel()
                    send(viewModel, PinnedPageEvent.Menu(ChatEvent.ShowMessageActions(3)))
                    val sheet = checkNotNull(viewModel.messageActions.value)
                    send(viewModel, PinnedPageEvent.Menu(action.eventFor(sheet)))
                    viewModel.messageActions.value != null
                }

            // Not offered for a pin, which is sent and pinned; saving to the gallery is the selection toolbar's.
            val notOffered =
                setOf(MessageAction.Resend, MessageAction.Pin, MessageAction.PinForSelf, MessageAction.SaveToGallery)
            assertEquals(notOffered + MessageAction.React, staysOpen.toSet())
        }

    @Test
    fun `a pinned sticker's set opens in the conversation`() =
        runTest {
            pinThree()
            val viewModel = viewModel()

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ShowStickerSet(2)))

            assertEquals(PinnedJumps.Jump(2, ChatEvent.ShowStickerSet(2)), jumps.take(PRIVATE_CHAT, null))
        }

    @Test
    fun `replying, forwarding and quoting go to the conversation with the pin, and the page leaves`() =
        runTest {
            pinThree()
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)
            val quote = ReplyEvent.Quote(3, listOf("Release notes"))
            val askedBefore = actions.propertyRequests.size

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.Reply(2)))
            val reply = jumps.take(PRIVATE_CHAT, null)
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.Forward(1)))
            val forward = jumps.take(PRIVATE_CHAT, null)
            send(viewModel, PinnedPageEvent.Menu(quote))
            val quoted = jumps.take(PRIVATE_CHAT, null)

            assertEquals(PinnedJumps.Jump(2, ChatEvent.Reply(2)), reply)
            assertEquals(PinnedJumps.Jump(1, ChatEvent.Forward(1)), forward)
            assertEquals(PinnedJumps.Jump(3, quote), quoted)
            assertEquals(List(3) { PinnedPageEffect.Leave }, effects)
            // Replying and forwarding are checked on the page first; the conversation checks the quote.
            assertEquals(listOf(2L, 1L), actions.propertyRequests.drop(askedBefore))
        }

    @Test
    fun `deleting a pin from the menu asks first, then deletes it`() =
        runTest {
            pinThree()
            val viewModel = viewModel()

            send(viewModel, PinnedPageEvent.Menu(ChatEvent.Delete(2)))
            val asked = viewModel.deleteDialog.value
            send(viewModel, PinnedPageEvent.Menu(ChatEvent.ConfirmDelete(forEveryone = true)))

            assertNotNull(asked)
            assertEquals(listOf("delete:$PRIVATE_CHAT:[2]:true"), actions.calls)
            assertNull(viewModel.deleteDialog.value)
        }

    @Test
    fun `a pin's thread opens above the page, its location in a maps app, Update Pingogram the release page`() =
        runTest {
            val location = MessageContent.Location(Location(52.5, 13.4), livePeriod = 0)
            pinned.setPinned(
                PRIVATE_CHAT,
                message(3, date = NOW, content = location),
                message(2, date = NOW, content = ContentPreviewData.venue),
                text(1, "Comments are open", NOW),
            )
            threads.threads[PRIVATE_CHAT to 1L] =
                MessageThread(PRIVATE_CHAT + 1, threadId = 40, persistentListOf(), 3, 0, 0, 0)
            val viewModel = viewModel()
            val effects = effectsOf(viewModel)

            send(viewModel, PinnedPageEvent.OpenThread(1))
            threads.threads.clear()
            send(viewModel, PinnedPageEvent.OpenThread(1))
            send(viewModel, PinnedPageEvent.OpenLocation(3))
            send(viewModel, PinnedPageEvent.OpenLocation(2))
            send(viewModel, PinnedPageEvent.OpenLocation(1))
            send(viewModel, PinnedPageEvent.OpenUpdatePage)

            val venue = ContentPreviewData.venue.venue.location
            assertEquals(
                listOf(
                    PinnedPageEffect.OpenThread(PRIVATE_CHAT + 1, MessageTopic.Thread(40)),
                    PinnedPageEffect.ShowError(DomainError.NotFound),
                    PinnedPageEffect.OpenLocation(ChatEffect.OpenLocation(52.5, 13.4, label = null)),
                    PinnedPageEffect.OpenLocation(
                        ChatEffect.OpenLocation(venue.latitude, venue.longitude, "Brandenburger Tor"),
                    ),
                    PinnedPageEffect.OpenUrl(ChatViewModel.LATEST_RELEASE_URL),
                ),
                effects,
            )
        }

    @Test
    fun `the route names the conversation's topic, and back`() {
        listOf(
            null,
            MessageTopic.Forum(7),
            MessageTopic.Thread(9),
            MessageTopic.SavedMessages(4),
            MessageTopic.DirectMessages(5),
        ).forEach { topic -> assertEquals(topic, topic.pinnedMessagesRoute(PRIVATE_CHAT).topic) }
        assertEquals(
            PinnedMessagesRoute(PRIVATE_CHAT, topicId = 7),
            MessageTopic.Forum(7).pinnedMessagesRoute(PRIVATE_CHAT),
        )
    }

    /** The document with a file of its own, [fileId], so that several can be pinned at once. */
    private fun MessageContent.Document.withFile(fileId: Int): MessageContent.Document =
        copy(document = document.copy(file = FileRef(fileId, size = 4)))

    private fun text(
        id: Long,
        text: String,
        date: java.time.Instant,
    ): Message =
        message(
            id,
            date = date,
            content = MessageContent.Text(FormattedText(text, persistentListOf()), linkPreview = null),
        )

    private fun link(
        id: Long,
        text: String,
        date: java.time.Instant,
    ): Message {
        val url = text.substringAfter(' ').substringAfter(' ')
        val entity = TextEntity(text.indexOf(url), url.length, TextEntityType.Url)
        return message(
            id,
            date = date,
            content = MessageContent.Text(FormattedText(text, persistentListOf(entity)), linkPreview = null),
        )
    }

    private companion object {
        const val FILE_REPORT = 701
        const val FILE_PICTURE = 702
        const val FILE_NOTES = 703
        const val FILE_VOICE = 704
    }
}
