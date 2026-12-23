package dev.kyralabs.pingogram.feature.chats.ui.folder

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.ChatFolder
import dev.kyralabs.pingogram.core.domain.model.ChatFolderSettings
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.repository.ChatFolderRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * "Add to folder" in the chat list's selection mode (`REQUIREMENTS.md` FR-L8), apart from the list's own view model:
 * the sheet's folders and what a tap on one does.
 *
 * - **A folder's room** ([FolderRoom]) follows TDLib's updates while the sheet is open. A chat is in a folder that
 *   lists it, also by the folder's rules (`Chat.lists`). [ChatFolderRepository.foldersToAdd] leaves a folder out when
 *   it includes the chat already or is full, so one left out that does not list the chat is full.
 * - **Adding** goes chat by chat, only those the folder does not hold, and stops at the first failure.
 * - **Undo** edits the folder as it is then: the added chats leave it, and those it had left out are left out again.
 *
 * The chats of an open sheet are in the [SavedStateHandle], so it stays open over process death.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AddToFolderViewModel
    @Inject
    constructor(
        private val chatRepository: ChatRepository,
        private val folderRepository: ChatFolderRepository,
        private val savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val effectChannel = Channel<AddToFolderEffect>(Channel.BUFFERED)
        val effects: Flow<AddToFolderEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<AddToFolderUiState> =
            combine(chatRepository.folders, savedStateHandle.getStateFlow(KEY_CHATS, LongArray(0)), ::Pair)
                .flatMapLatest { (folders, chatIds) ->
                    val closed = AddToFolderUiState(hasFolders = folders.isNotEmpty())
                    if (folders.isEmpty() || chatIds.isEmpty()) {
                        flowOf(closed)
                    } else {
                        foldersOf(chatIds.toSet()).mapLatest { closed.copy(choices = choices(folders, it)) }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AddToFolderUiState())

        fun onEvent(event: AddToFolderEvent) {
            when (event) {
                is AddToFolderEvent.Open -> savedStateHandle[KEY_CHATS] = event.chatIds.toLongArray()
                AddToFolderEvent.Close -> savedStateHandle[KEY_CHATS] = LongArray(0)
                is AddToFolderEvent.Choose -> add(event.folderId)
                is AddToFolderEvent.Undo -> undo(event.added)
            }
        }

        /** The folders each of [chatIds] is in, then every change; none for a chat TDLib has not announced. */
        private fun foldersOf(chatIds: Set<Long>): Flow<Map<Long, Set<Int>>> =
            chatRepository
                .chats(chatIds)
                .map { chats ->
                    chatIds.associateWith { id ->
                        chats[id]?.lists.orEmpty().mapNotNullTo(HashSet()) { (it as? ChatListType.Folder)?.id }
                    }
                }.distinctUntilChanged()

        private suspend fun choices(
            folders: List<ChatFolder>,
            foldersOf: Map<Long, Set<Int>>,
        ): ImmutableList<FolderChoice> {
            // Where TDLib does not say, the folder is offered, and adding says what is wrong.
            val takers =
                foldersOf.mapValues { (chatId, _) -> folderRepository.foldersToAdd(chatId).getOrNull() }
            return folders
                .map { folder ->
                    val missing = foldersOf.filterValues { folder.id !in it }.keys
                    val room =
                        when {
                            missing.isEmpty() -> FolderRoom.Done
                            missing.any { takers[it]?.contains(folder.id) != false } -> FolderRoom.Open
                            else -> FolderRoom.Full
                        }
                    FolderChoice(folder.id, folder.title.text, folder.iconName, room)
                }.toImmutableList()
        }

        private fun add(folderId: Int) {
            val chatIds = savedStateHandle.get<LongArray>(KEY_CHATS)?.toSet().orEmpty()
            savedStateHandle[KEY_CHATS] = LongArray(0)
            viewModelScope.launch {
                val folder = chatRepository.folders.first().firstOrNull { it.id == folderId } ?: return@launch
                val missing = foldersOf(chatIds).first().filterValues { folderId !in it }.keys
                if (missing.isEmpty()) return@launch
                // Adding a chat drops it from those the folder leaves out, which "Undo" brings back.
                val excluded =
                    folderRepository
                        .folder(folderId)
                        .getOrNull()
                        ?.excludedChatIds
                        .orEmpty()
                var error: DomainError? = null
                val added =
                    missing.takeWhile { chatId ->
                        folderRepository.addChat(folderId, chatId).onFailure { error = it } is Outcome.Success
                    }
                val effect =
                    if (added.isEmpty()) {
                        error?.let(AddToFolderEffect::ShowError)
                    } else {
                        val chats = AddedChats(folderId, added, added.filter { it in excluded })
                        AddToFolderEffect.Added(chats, folder.title.text, missing.size, error)
                    }
                effect?.let(effectChannel::trySend)
            }
        }

        private fun undo(added: AddedChats) {
            viewModelScope.launch {
                val result =
                    when (val folder = folderRepository.folder(added.folderId)) {
                        is Outcome.Failure -> folder
                        is Outcome.Success -> folderRepository.editFolder(added.folderId, folder.value.without(added))
                    }
                result.onFailure { effectChannel.trySend(AddToFolderEffect.ShowError(it)) }
            }
        }

        private companion object {
            const val KEY_CHATS = "chatList.addToFolder"
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }

/** This folder without the chats [added] to it, leaving out those it left out before. */
private fun ChatFolderSettings.without(added: AddedChats): ChatFolderSettings =
    copy(
        pinnedChatIds = pinnedChatIds.filterNot { it in added.chatIds }.toImmutableList(),
        includedChatIds = includedChatIds.filterNot { it in added.chatIds }.toImmutableList(),
        excludedChatIds = (excludedChatIds + added.excludedIds).distinct().toImmutableList(),
    )
