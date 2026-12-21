package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.CompactChatListRepository
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.domain.repository.SwipeAction
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * What swiping a chat row does (Appearance → Chat list → Swipe actions): toward the end ([start], from the start
 * edge) and toward the start ([end]). The defaults are read and archive, until the settings are read. With
 * [changesFolder], rows do not swipe: swiping the list shows the folder tab beside the selected one ([folderSwipe]).
 * It carries the chat list's other device settings too, as the same settings hold them: whether the folder tabs end
 * in "Edit folders" ([editFoldersButton], Appearance → Chat list → "Edit folders button", on by default), and whether
 * rows show the kind of chat before its name ([chatTypeIcons], "Chat type icons", on by default), what the folder
 * tabs show ([folderTabStyle], "Folder tabs", their names by default), and whether they show their unread counts
 * ([folderCounters], "Unread counters", on by default), whether those counters include muted chats
 * ([folderCountersIncludeMuted], off by default), whether the folder tabs sit at the bottom of the chat list
 * ([folderTabsAtBottom], off by default), and whether the header offers Drafts ([draftsButton],
 * Settings → Chats → "Drafts shortcut", on by default), and whether rows are compact ([compact], Settings → Chats →
 * "Compact chat list", off by default, `REQUIREMENTS.md` FR-X19).
 */
@Immutable
data class ChatSwipes(
    val start: SwipeAction = SwipeAction.Read,
    val end: SwipeAction = SwipeAction.Archive,
    val changesFolder: Boolean = false,
    val editFoldersButton: Boolean = true,
    val chatTypeIcons: Boolean = true,
    val folderTabStyle: FolderTabStyle = FolderTabStyle.Text,
    val folderCounters: Boolean = true,
    val folderCountersIncludeMuted: Boolean = false,
    val folderTabsAtBottom: Boolean = false,
    val draftsButton: Boolean = true,
    val compact: Boolean = false,
)

/**
 * The swipes the rows of a chat list take, provided by its route from [ChatSwipesViewModel]. Static: it changes only
 * when the user picks other swipes, and every row reads it.
 */
internal val LocalChatSwipes = staticCompositionLocalOf { ChatSwipes() }

/**
 * The chat list's swipes, read from the device's settings ([ChatListSettingsRepository], and whether rows are compact
 * from [CompactChatListRepository]) for its route to pass on.
 */
@HiltViewModel
class ChatSwipesViewModel
    @Inject
    constructor(
        repository: ChatListSettingsRepository,
        compactRepository: CompactChatListRepository,
    ) : ViewModel() {
        val swipes: StateFlow<ChatSwipes> =
            combine(repository.settings, compactRepository.enabled) { settings, compact ->
                ChatSwipes(
                    start = settings.startSwipe,
                    end = settings.endSwipe,
                    changesFolder = settings.swipeChangesFolder,
                    editFoldersButton = settings.showEditFoldersButton,
                    chatTypeIcons = settings.showChatTypeIcons,
                    folderTabStyle = settings.folderTabStyle,
                    folderCounters = settings.showFolderTabCounters,
                    folderCountersIncludeMuted = settings.folderTabCountersIncludeMuted,
                    folderTabsAtBottom = settings.folderTabsAtBottom,
                    draftsButton = settings.showDraftsButton,
                    compact = compact,
                )
            }.distinctUntilChanged()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ChatSwipes())

        private companion object {
            /** Keeps the swipes through a rotation, as every screen's view model does. */
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/**
 * The action [swipe] does on this row, as the row allows it: read or unread, archive or unarchive, pin or unpin, mute
 * or unmute (none where the chat cannot be muted), delete (which asks first); null for [SwipeAction.None], a direction
 * the row does not swipe.
 */
internal fun ChatListItemModel.rowActionFor(swipe: SwipeAction): ChatRowAction? =
    when (swipe) {
        SwipeAction.Read -> either(ChatRowAction.MarkAsRead, ChatRowAction.MarkAsUnread)
        SwipeAction.Archive -> either(ChatRowAction.Unarchive, ChatRowAction.Archive)
        SwipeAction.Pin -> either(ChatRowAction.Unpin, ChatRowAction.Pin)
        SwipeAction.Mute -> either(ChatRowAction.Unmute, ChatRowAction.Mute)
        SwipeAction.Delete -> ChatRowAction.Delete.takeIf { it in actions }
        SwipeAction.None -> null
    }

/** Unread count shown on [this] folder tab under [swipes], or 0 while counters are off. */
internal fun FolderTab.shownUnreadCount(swipes: ChatSwipes): Int =
    when {
        !swipes.folderCounters -> 0
        swipes.folderCountersIncludeMuted -> allUnreadCount
        else -> unreadCount
    }

/** [first] where the row has it, else [second] where it has that, else nothing. */
private fun ChatListItemModel.either(
    first: ChatRowAction,
    second: ChatRowAction,
): ChatRowAction? =
    when {
        first in actions -> first
        second in actions -> second
        else -> null
    }
