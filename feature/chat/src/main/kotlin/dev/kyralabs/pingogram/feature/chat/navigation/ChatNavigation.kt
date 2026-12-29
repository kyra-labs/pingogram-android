package dev.kyralabs.pingogram.feature.chat.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.ui.photoedit.LocalPhotoEditResults
import dev.kyralabs.pingogram.core.ui.theme.SharedAxisDistance
import dev.kyralabs.pingogram.core.ui.theme.sharedAxisXEnter
import dev.kyralabs.pingogram.core.ui.theme.sharedAxisXExit
import dev.kyralabs.pingogram.core.ui.trace.tracedDisposal
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.rememberSeekableSteps
import dev.kyralabs.pingogram.feature.chat.ui.ChatRoute
import dev.kyralabs.pingogram.feature.chat.ui.kept.ConversationPlace
import dev.kyralabs.pingogram.feature.chat.ui.kept.rememberKeptConversation
import dev.kyralabs.pingogram.feature.chat.ui.rememberConversationViewModelStoreOwner
import dev.kyralabs.pingogram.core.navigation.ChatRoute as ChatDestination

/**
 * Adds the conversation of a chat, [ChatDestination], to the graph, opened at its message if the route names one, of
 * its forum topic or message thread if it names one (a forum without opens its topic list); [onBack] leaves it, and
 * [onOpenMedia] opens a tapped photo, video or GIF of the chat in the media viewer, which it grows into (the
 * destination provides its animated visibility scope for that container transform). [onOpenChat] opens the chat
 * messages were forwarded to, from the snackbar after forwarding, and a group or channel a mention names;
 * [onOpenProfile] a user's profile, from the title of a private chat, a sender's avatar or name, or a mention;
 * [onOpenChatInfo] the info page of a group or channel, from its title; [onOpenThread] pushes a forum topic or a
 * message thread opened from it, a [ChatDestination] too; [onOpenScheduledMessages] the list of the chat's scheduled
 * messages, from their bar (`scheduledMessagesScreen`); [onOpenWallpaper] a private or secret chat's own wallpaper
 * page, from More options. [onOpenNextChat] opens the next unread channel, which a read
 * channel offers, in the conversation's place ([onOpenChat] without it), and [onOpenNextTopic] the next unread forum
 * topic, which a read topic offers, in its place ([onOpenThread] without it). [onOpenMessage] opens a chat at a
 * message: the original of a post forwarded from a channel ([onOpenChat] without it). [onOpenMiniApp] opens a bot's
 * Mini App from its buttons.
 */
fun NavGraphBuilder.chatScreen(
    onBack: () -> Unit,
    onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
    onOpenChat: (chatId: Long) -> Unit = {},
    onOpenThread: (ChatDestination) -> Unit = {},
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    onOpenScheduledMessages: ((chatId: Long) -> Unit)? = null,
    onOpenWallpaper: ((chatId: Long) -> Unit)? = null,
    onOpenNextChat: ((chatId: Long) -> Unit)? = null,
    onOpenNextTopic: ((ChatDestination) -> Unit)? = null,
    onOpenMessage: ((chatId: Long, messageId: Long) -> Unit)? = null,
    onOpenMiniApp: ((MiniAppRoute) -> Unit)? = null,
) {
    composable<ChatDestination> { entry ->
        val route = entry.toRoute<ChatDestination>()
        // What the photo editor, opened above, hands back (docs/adr/0054-photo-editor.md §3).
        CompositionLocalProvider(LocalPhotoEditResults provides entry.savedStateHandle) {
            ProvideNavAnimatedVisibilityScope(this) {
                ChatRoute(
                    chatId = route.chatId,
                    messageId = route.messageId,
                    topic = route.topic,
                    onBack = onBack,
                    onOpenMedia = onOpenMedia,
                    onOpenChat = onOpenChat,
                    focusComposer = route.focusComposer,
                    onOpenThread = { chatId, topic -> onOpenThread(destinationOf(chatId, topic)) },
                    onOpenProfile = onOpenProfile,
                    onOpenChatInfo = onOpenChatInfo,
                    onOpenScheduledMessages = onOpenScheduledMessages,
                    onOpenWallpaper = onOpenWallpaper,
                    onOpenNextChat = onOpenNextChat,
                    onOpenNextTopic =
                        onOpenNextTopic?.let { open ->
                            { chatId, topicId -> open(ChatDestination(chatId, topicId = topicId)) }
                        },
                    onOpenMessage = onOpenMessage,
                    onOpenMiniApp = onOpenMiniApp,
                )
            }
        }
    }
}

/**
 * The saved state of the back-stack entry the layout is drawn in, which the photo editor opens above and hands its
 * edit back to (`docs/adr/0054-photo-editor.md` §3).
 */
@Composable
private fun entryResults(): SavedStateHandle? =
    (LocalViewModelStoreOwner.current as? NavBackStackEntry)?.savedStateHandle

/**
 * The conversation of chat [chatId] in the detail pane of the Chats tab's list-detail layout (`docs/ARCHITECTURE.md`,
 * Navigation): the same screen as [ChatDestination], with the top bar's back button only where [onBack] is given,
 * i.e. when the pane shows alone, opened at [messageId] if not null (a message found by search), or in forum topic
 * [topicId] if not null (a topic the chat list's row names), whose back button then closes the pane. [onOpenMedia]
 * opens a tapped photo, video or GIF in the media viewer, full screen above the whole layout; [onOpenChat] the chat
 * messages were forwarded to; [onOpenProfile] a user's profile and [onOpenChatInfo] a group's or channel's info page,
 * which the layout pushes above itself or shows beside the conversation; [onOpenScheduledMessages] the chat's scheduled
 * messages, and [onOpenWallpaper] a chat's own wallpaper page, which it pushes above itself; [onOpenMessage] a chat at
 * a message, the original of a post forwarded from a channel; [onLeft] closes the pane once the user left or deleted
 * the chat from its More options ([onBack] where not given).
 *
 * Each chat, and each message it is opened at, gets a fresh composition and view model: its own saved UI state (the
 * scroll position), and a [ViewModelStoreOwner][androidx.lifecycle.ViewModelStoreOwner] of its own
 * ([rememberConversationViewModelStoreOwner]), which keeps the view model across rotations and clears it once the pane
 * shows another chat or leaves, closing the chat first: after the frame that disposes of the conversation, never in
 * it; while the photo editor covers the pane it stays, with the photo being edited. In the store of the Chats tab
 * every chat ever shown would keep its view model, its messages and its saved state until logout
 * (`docs/PERFORMANCE.md` §3), so the pane keeps the saved state of the conversation it shows alone
 * ([rememberKeptConversation]), for process death and for what covers it.
 *
 * The layout may move the pane to another place on screen (movable content), which keeps its composition and its view
 * models. [opening] then says which opening of the pane this is: one closed and one opened after it at the same chat
 * share nothing.
 *
 * A forum topic or message thread opened in the pane (`REQUIREMENTS.md` FR-C9: a topic of the forum's topic list, a
 * post's comments) shows in the pane, in place of what opened it, on Material's shared axis X ([PaneThreads]); back,
 * and its top bar's back button, return to it. They are saved with the pane, so they survive rotation and process
 * death.
 *
 * With [focusComposer] (the chat was opened from the list with a hardware keyboard, `docs/DESIGN_SYSTEM.md` §9), the
 * composer's text field takes the focus once it shows, so typing can start at once; a chat without a composer
 * leaves the focus where it was.
 *
 * With [savedMessages] (the chat list's row said the chat is the user's own Saved Messages), the conversation shows
 * from its first frame without finding out what the chat is ([ChatRoute]).
 */
@Suppress("LongParameterList") // The chat and where in it, what it opens elsewhere, and the composer's focus.
@Composable
fun ChatPane(
    chatId: Long,
    onBack: (() -> Unit)?,
    onOpenMedia: (chatId: Long, messageId: Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenChat: (chatId: Long) -> Unit = {},
    messageId: Long? = null,
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    focusComposer: Boolean = false,
    onOpenScheduledMessages: ((chatId: Long) -> Unit)? = null,
    onOpenWallpaper: ((chatId: Long) -> Unit)? = null,
    onOpenMessage: ((chatId: Long, messageId: Long) -> Unit)? = null,
    topicId: Int? = null,
    onOpenMiniApp: ((MiniAppRoute) -> Unit)? = null,
    onLeft: (() -> Unit)? = onBack,
    savedMessages: Boolean = false,
    opening: Int = 0,
) {
    val kept = rememberKeptConversation()
    key(chatId, messageId, topicId) {
        var threads by rememberSaveable(stateSaver = PaneThreads.Saver) { mutableStateOf(PaneThreads()) }
        val placeOf = { top: PaneThread? -> panePlace(opening, chatId, messageId, topicId, top) }
        SideEffect { kept.show(placeOf(threads.entries.lastOrNull())) }
        // Back from a topic or thread follows the predictive back gesture, the one below sliding in with its progress
        // (docs/DESIGN_SYSTEM.md §5.1, Q-08).
        val steps =
            rememberSeekableSteps(
                current = threads,
                backTo = threads.popped().takeIf { threads.entries.isNotEmpty() },
                key = { it.entries },
                onBack = { threads = threads.popped() },
            )
        val motionScheme = MaterialTheme.motionScheme
        val distance = with(LocalDensity.current) { SharedAxisDistance.roundToPx() }
        steps.transition.AnimatedContent(
            transitionSpec = { threadSteps(motionScheme, distance) },
            contentKey = { it.lastOrNull() },
        ) { shown ->
            val top = shown.lastOrNull()
            CompositionLocalProvider(
                // Read before the conversation's own store, which is no back-stack entry, takes the owner's place.
                LocalPhotoEditResults provides entryResults(),
                LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(kept, placeOf(top)),
            ) {
                tracedDisposal("chat.route.dispose") {
                    ChatRoute(
                        chatId = top?.chatId ?: chatId,
                        messageId = messageId.takeIf { top == null },
                        topic = top?.topic ?: topicId?.let(MessageTopic::Forum),
                        onBack = if (top == null) onBack else ({ threads = threads.popped() }),
                        onOpenMedia = onOpenMedia,
                        modifier = modifier,
                        onOpenChat = onOpenChat,
                        onOpenThread = { opened, topic -> threads = threads.pushed(PaneThread(opened, topic)) },
                        // A read topic's next unread topic takes its place among the threads opened here.
                        onOpenNextTopic =
                            if (top != null) {
                                { opened, topicId ->
                                    threads =
                                        threads.popped().pushed(PaneThread(opened, MessageTopic.Forum(topicId)))
                                }
                            } else {
                                null
                            },
                        onOpenProfile = onOpenProfile,
                        onOpenChatInfo = onOpenChatInfo,
                        focusComposer = focusComposer && top == null,
                        onOpenScheduledMessages = onOpenScheduledMessages,
                        onOpenWallpaper = onOpenWallpaper,
                        onOpenMessage = onOpenMessage,
                        onOpenMiniApp = onOpenMiniApp,
                        onLeft = onLeft,
                        savedMessages = savedMessages && top == null,
                    )
                }
            }
        }
    }
}

/** The forum topic or message thread of a [ChatDestination]; null for the whole chat. */
private val ChatDestination.topic: MessageTopic?
    get() =
        topicId?.let(MessageTopic::Forum)
            ?: threadId?.let(MessageTopic::Thread)
            ?: directMessagesTopicId?.let(MessageTopic::DirectMessages)

/** The destination of [topic] of chat [chatId]. */
internal fun destinationOf(
    chatId: Long,
    topic: MessageTopic,
) = when (topic) {
    is MessageTopic.Forum -> ChatDestination(chatId, topicId = topic.topicId)

    is MessageTopic.Thread -> ChatDestination(chatId, threadId = topic.threadId)

    // Saved Messages shows its topics as tabs of its own conversation.
    is MessageTopic.SavedMessages -> ChatDestination(chatId)

    is MessageTopic.DirectMessages -> ChatDestination(chatId, directMessagesTopicId = topic.topicId)
}

/** Material's shared axis X: forward to a topic or thread opened in the pane, backward from it. */
private fun AnimatedContentTransitionScope<List<PaneThread>>.threadSteps(
    motionScheme: MotionScheme,
    distance: Int,
): ContentTransform {
    val forward = targetState.size >= initialState.size
    return sharedAxisXEnter(motionScheme, distance, forward) togetherWith
        sharedAxisXExit(motionScheme, distance, forward)
}

/**
 * The place of what a pane shows at its opening [opening], at chat [chatId], [messageId] and [topicId]: [top], or the
 * chat if null.
 */
private fun panePlace(
    opening: Int,
    chatId: Long,
    messageId: Long?,
    topicId: Int?,
    top: PaneThread?,
): ConversationPlace {
    val spot = listOf(opening, chatId, messageId, topicId) + top?.saved().orEmpty()
    return ConversationPlace(top?.chatId ?: chatId, spot.joinToString())
}

/** A forum topic or message thread [topic] of chat [chatId], opened in the detail pane. */
private data class PaneThread(
    val chatId: Long,
    val topic: MessageTopic,
) {
    /** Its chat's id, kind (0 topic, 1 thread, 2 Saved Messages topic, 3 direct messages topic) and id. */
    fun saved(): List<Long> =
        when (topic) {
            is MessageTopic.Forum -> listOf(chatId, KIND_TOPIC, topic.topicId.toLong())
            is MessageTopic.Thread -> listOf(chatId, KIND_THREAD, topic.threadId)
            is MessageTopic.SavedMessages -> listOf(chatId, KIND_SAVED, topic.topicId)
            is MessageTopic.DirectMessages -> listOf(chatId, KIND_DIRECT, topic.topicId)
        }

    companion object {
        const val SAVED_FIELDS = 3
        private const val KIND_TOPIC = 0L
        private const val KIND_THREAD = 1L
        private const val KIND_SAVED = 2L
        private const val KIND_DIRECT = 3L

        /** The one [saved] wrote as [fields]. */
        fun of(fields: List<Long>): PaneThread {
            val (chatId, kind, id) = fields
            val topic =
                when (kind) {
                    KIND_TOPIC -> MessageTopic.Forum(id.toInt())
                    KIND_SAVED -> MessageTopic.SavedMessages(id)
                    KIND_DIRECT -> MessageTopic.DirectMessages(id)
                    else -> MessageTopic.Thread(id)
                }
            return PaneThread(chatId, topic)
        }
    }
}

/** The forum topics and message threads opened in the detail pane, oldest first: the last one shows. */
private data class PaneThreads(
    val entries: List<PaneThread> = emptyList(),
) {
    fun pushed(entry: PaneThread) = PaneThreads(entries + entry)

    fun popped() = PaneThreads(entries.dropLast(1))

    companion object {
        /** Saves them one after the other, [PaneThread.SAVED_FIELDS] numbers each. */
        val Saver: Saver<PaneThreads, LongArray> =
            Saver(
                save = { threads -> threads.entries.flatMap(PaneThread::saved).toLongArray() },
                restore = { saved ->
                    PaneThreads(saved.toList().chunked(PaneThread.SAVED_FIELDS).map(PaneThread::of))
                },
            )
    }
}
