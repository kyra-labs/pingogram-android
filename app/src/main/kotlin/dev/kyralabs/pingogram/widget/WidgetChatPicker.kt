package dev.kyralabs.pingogram.widget

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalChatNamesRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalNameChats
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.domain.repository.shownName
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.domain.usecase.PickableChats
import dev.kyralabs.pingogram.core.navigation.WidgetChatPickerRoute
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A chat the picker offers: its title (a string resource in its place for Saved Messages and a deleted account,
 * [titleRes]), photo, avatar shape and placeholder icon (Saved Messages' bookmark).
 */
@Immutable
data class WidgetPickerChat(
    val id: Long,
    val title: String,
    val photo: ProfilePhoto?,
    val shape: AvatarShape,
    val placeholderIcon: Int? = null,
    val titleRes: Int? = null,
)

/** The picker: the [chats] as far as they are loaded, or those [query] found, and how they [load]. */
@Immutable
data class WidgetChatPickerState(
    val chats: ImmutableList<WidgetPickerChat> = persistentListOf(),
    val load: OfferedChats.Load = OfferedChats.Load(isLoading = true),
    val query: String = "",
)

/** Keeps a chat in a Conversation widget, behind a seam so the view model's tests need no launcher. */
fun interface WidgetChatChooser {
    /** Keeps chat [chatId] of the account in [slot] in widget [appWidgetId]; false when it is no such widget. */
    suspend fun choose(
        appWidgetId: Int,
        slot: Int,
        chatId: Long,
    ): Boolean
}

/**
 * Keeps the chat in the widget's Glance state ([ConversationWidgetSetup.choose]) on [dispatcher], off the main thread:
 * it asks the system for the widget, writes the widget's state and asks for it to be drawn again.
 */
internal class GlanceWidgetChatChooser internal constructor(
    private val context: Context,
    private val dispatcher: CoroutineDispatcher,
    private val setup: suspend (Context, Int, Int, Long) -> Boolean,
) : WidgetChatChooser {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @Dispatcher(IO) dispatcher: CoroutineDispatcher,
    ) : this(context, dispatcher, ConversationWidgetSetup::choose)

    override suspend fun choose(
        appWidgetId: Int,
        slot: Int,
        chatId: Long,
    ): Boolean = withContext(dispatcher) { setup(context, appWidgetId, slot, chatId) }
}

/**
 * What the picker reads of the shown account: its chats, their search, users, its locked chats, which supergroups are
 * forums (their avatars are rounded squares), and the chats' names on this phone (FR-X20).
 */
internal class WidgetPickerSources
    @Inject
    constructor(
        val chats: ChatRepository,
        val search: SearchRepository,
        val users: UserRepository,
        groups: GroupRepository,
        chatLock: ChatLockRepository,
        localChatNames: LocalChatNamesRepository,
    ) {
        /** Every locked chat, also while they are open: the widget never shows one. */
        val lockedChatIds: Flow<Set<Long>> = chatLock.lockedChatIds

        val forums: Flow<Set<Long>> =
            groups.supergroups.map { supergroups ->
                supergroups.values
                    .filter { it.isForum }
                    .map { it.id }
                    .toSet()
            }

        val localNames: Flow<Map<Long, String>> = localChatNames.names
    }

/**
 * The Conversation widget's chat picker (board 33): the shown account's main chat list, a page at a time as the list
 * asks for it ([onLoadMore]), or its chats a query finds, loaded or not ([PickableChats]); without secret chats (whose
 * messages stay off the home screen) and locked chats, open or not (`docs/adr/0029-locked-chats.md`). Picking a chat
 * keeps it in the widget ([WidgetChatChooser]) and closes the picker ([closed]). The list is read and mapped on
 * [dispatcher], off the main thread: it runs again for every chat update.
 */
@HiltViewModel
class WidgetChatPickerViewModel
    internal constructor(
        savedStateHandle: SavedStateHandle,
        sources: WidgetPickerSources,
        private val activeSlot: StateFlow<Int>,
        private val chooser: WidgetChatChooser,
        dispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        @Inject
        internal constructor(
            savedStateHandle: SavedStateHandle,
            sources: WidgetPickerSources,
            graphs: AccountGraphs,
            chooser: GlanceWidgetChatChooser,
            @Dispatcher(Default) dispatcher: CoroutineDispatcher,
        ) : this(savedStateHandle, sources, graphs.activeSlot, chooser, dispatcher)

        private val appWidgetId = savedStateHandle.toRoute<WidgetChatPickerRoute>().appWidgetId

        private val query = MutableStateFlow("")

        private val closedChannel = Channel<Unit>(Channel.CONFLATED)

        /** One event once a chat is kept in the widget, or the widget turned out to be none. */
        val closed: Flow<Unit> = closedChannel.receiveAsFlow()

        private val localNameChats = LocalNameChats(sources.localNames, sources.users, sources.chats)

        private val pickable =
            PickableChats(
                chats = sources.chats,
                search = sources.search,
                query = query,
                scope = viewModelScope,
                lists = listOf(ChatListType.Main),
                named = { text -> localNameChats.matching(text, Locale.getDefault()) },
            )

        val state: StateFlow<WidgetChatPickerState> =
            combine(
                pickable.offeredWith(picked = flowOf(emptySet()), hidden = sources.lockedChatIds),
                sources.forums,
                // Names only: profiles, which no one going online changes.
                combine(sources.users.profiles, sources.localNames, ::Pair),
                sources.users.myUserId,
                query,
            ) { offered, forumIds, (userMap, localNames), me, typed ->
                WidgetChatPickerState(
                    chats =
                        offered.chats
                            .filter { it.type !is ChatType.Secret }
                            .map { it.toPickerChat(userMap, me, forumIds, it.shownTitle(userMap, localNames)) }
                            .toImmutableList(),
                    load = offered.load,
                    query = typed,
                )
            }.flowOn(dispatcher)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), WidgetChatPickerState())

        fun onQueryChange(text: String) {
            query.value = text
        }

        /** The end of the list comes near: loads the next page of chats. */
        fun onLoadMore() {
            pickable.loadMore()
        }

        /** Keeps [chatId] in the widget, then closes; nothing more on a second tap while the first is kept. */
        fun onPick(chatId: Long) {
            viewModelScope.launch {
                chooser.choose(appWidgetId, activeSlot.value, chatId)
                closedChannel.send(Unit)
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

private fun Chat.toPickerChat(
    users: Map<Long, User>,
    myUserId: Long?,
    forums: Set<Long>,
    shownTitle: String,
): WidgetPickerChat {
    val type = type
    val userId = (type as? ChatType.Private)?.userId
    val isSavedMessages = userId != null && userId == myUserId
    val isDeleted = userId != null && users[userId]?.type == UserType.Deleted
    val supergroup = type as? ChatType.Supergroup
    return WidgetPickerChat(
        id = id,
        title = shownTitle,
        photo = if (isSavedMessages) null else photo,
        shape =
            AvatarShape.ofChat(
                isForum = supergroup != null && supergroup.supergroupId in forums,
                isGroup = type is ChatType.BasicGroup || (supergroup != null && !supergroup.isChannel),
                isChannel = supergroup?.isChannel == true,
                isSavedMessages = isSavedMessages,
            ),
        placeholderIcon =
            when {
                isSavedMessages -> UiR.drawable.ic_bookmark_filled
                isDeleted -> UiR.drawable.ic_person_filled
                else -> null
            },
        titleRes =
            when {
                isSavedMessages -> UiR.string.chat_saved_messages
                isDeleted -> UiR.string.user_deleted_account
                else -> null
            },
    )
}

/** The chat's name on this phone, unless it is a contact's (`REQUIREMENTS.md` FR-X20); else its title. */
private fun Chat.shownTitle(
    users: Map<Long, User>,
    localNames: Map<Long, String>,
): String {
    val userId = (type as? ChatType.Private)?.userId
    return localNames.shownName(id, isContact = userId != null && users[userId]?.isContact == true) ?: title
}
