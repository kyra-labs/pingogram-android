package dev.kyralabs.pingogram.feature.chats.ui.folder

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import kotlinx.collections.immutable.ImmutableList

/**
 * "Add to folder" (`REQUIREMENTS.md` FR-L8): the selection toolbar offers it only where the user [hasFolders];
 * [choices] are the open sheet's folders in the tabs' order, null while it is closed.
 */
@Immutable
data class AddToFolderUiState(
    val hasFolders: Boolean = false,
    val choices: ImmutableList<FolderChoice>? = null,
)

/** A folder in the sheet, by its [title] (user content) and TDLib's [iconName], and its [room] for the chats. */
@Immutable
data class FolderChoice(
    val id: Int,
    val title: String,
    val iconName: String,
    val room: FolderRoom,
)

/** Whether a folder can take the selected chats. */
enum class FolderRoom {
    /** At least one of them can go there. */
    Open,

    /** It holds them all already. */
    Done,

    /** It has as many chats as Telegram allows: none of those missing can go there. */
    Full,
}

sealed interface AddToFolderEvent {
    /** "Add to folder" on the selected chats: opens the sheet. */
    data class Open(
        val chatIds: Set<Long>,
    ) : AddToFolderEvent

    /** The sheet was closed without a choice. */
    data object Close : AddToFolderEvent

    /** A folder was tapped: closes the sheet and adds the chats that are not in it. */
    data class Choose(
        val folderId: Int,
    ) : AddToFolderEvent

    /** The snackbar's "Undo": takes [added] out of the folder again. */
    data class Undo(
        val added: AddedChats,
    ) : AddToFolderEvent
}

/** The chats [chatIds] that were added to folder [folderId]; it left out [excludedIds] of them before. */
data class AddedChats(
    val folderId: Int,
    val chatIds: List<Long>,
    val excludedIds: List<Long>,
)

sealed interface AddToFolderEffect {
    /**
     * A snackbar with "Undo" says that [chats] went to the folder named [title]; where [error] stopped the rest of the
     * [requested] chats, it says how many went and why.
     */
    data class Added(
        val chats: AddedChats,
        val title: String,
        val requested: Int,
        val error: DomainError?,
    ) : AddToFolderEffect

    /** Nothing was added, or undoing failed: a snackbar says why. */
    data class ShowError(
        val error: DomainError,
    ) : AddToFolderEffect
}
