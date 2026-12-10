package dev.kyralabs.pingogram.feature.chats.ui.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.repository.ChatCreationRepository
import dev.kyralabs.pingogram.core.domain.repository.ContactRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.navigation.AddMembersRoute
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Adding people to group or channel [chatId] once it exists (`REQUIREMENTS.md` FR-P3), from its info page or members:
 * picking them from the contacts ([members], a [MemberPicker]), then [ChatCreationRepository.addMembers].
 *
 * - **Adding** sends the picks once, "Add" waiting meanwhile; with none picked, "Add" goes back. `FLOOD_WAIT` counts
 *   down; any other failure (the user's rights, a full group, the network) is a snackbar, and the picks stay.
 * - **Done**: back to the chat's page ([CreateChatEffect.OpenChat]). If Telegram did not add some of the people
 *   (their privacy settings), a dialog says who first and offers to share the chat's invite link ([NotAddedDialog]);
 *   it survives process death, as the picks do.
 *
 * It takes the repositories, the clock for the contacts' online dots, and the dispatcher and language that tests
 * replace, hence `LongParameterList` is suppressed.
 */
@Suppress("LongParameterList")
@HiltViewModel
class AddMembersViewModel internal constructor(
    private val chatId: Long,
    private val savedStateHandle: SavedStateHandle,
    private val repository: ChatCreationRepository,
    private val userRepository: UserRepository,
    contactRepository: ContactRepository,
    clock: WallClock,
    dispatcher: CoroutineDispatcher,
    locale: () -> Locale,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: ChatCreationRepository,
        userRepository: UserRepository,
        contactRepository: ContactRepository,
        clock: WallClock,
        @Dispatcher(Default) dispatcher: CoroutineDispatcher,
    ) : this(
        savedStateHandle.toRoute<AddMembersRoute>().chatId,
        savedStateHandle,
        repository,
        userRepository,
        contactRepository,
        clock,
        dispatcher,
        Locale::getDefault,
    )

    private val effectChannel = Channel<CreateChatEffect>(Channel.BUFFERED)

    /** One-off effects: back to the chat's page, sharing its link, and snackbars. */
    val effects: Flow<CreateChatEffect> = effectChannel.receiveAsFlow()

    private val picker =
        MemberPicker(
            scope = viewModelScope,
            savedStateHandle = savedStateHandle,
            contactRepository = contactRepository,
            clock = clock,
            dispatcher = dispatcher,
            locale = locale,
            keyPrefix = KEY_PREFIX,
            onTooMany = { effectChannel.trySend(CreateChatEffect.TooManyMembers) },
        )

    /** The contacts, the search and the picks. */
    val members: StateFlow<MemberPickerUiState> = picker.state

    private val mutableState = MutableStateFlow(NewChannelMembersUiState())

    /** The adding on its way, a countdown, or the people Telegram did not add. */
    val state: StateFlow<NewChannelMembersUiState> = mutableState.asStateFlow()

    private var floodWaitJob: Job? = null

    init {
        // People Telegram did not add, named before process death: the dialog shows again.
        savedStateHandle.get<LongArray>(KEY_NOT_ADDED)?.let { ids -> viewModelScope.launch { finish(ids.toList()) } }
    }

    fun onMembersEvent(event: MemberPickerEvent) = picker.onEvent(event)

    /** "Add": the people picked, once; back with none picked. */
    fun onAdd() {
        val state = mutableState.value
        val picked = picker.pickedUserIds
        when {
            state.isAdding || state.floodWait != null || state.notAdded != null -> Unit
            picked.isEmpty() -> close()
            else -> add(picked)
        }
    }

    fun onNotAddedEvent(event: NotAddedEvent) {
        val dialog = mutableState.value.notAdded ?: return
        when (event) {
            NotAddedEvent.ShareLink -> shareLink(dialog)
            NotAddedEvent.Dismiss -> close()
        }
    }

    private fun add(picked: List<Long>) {
        mutableState.update { it.copy(isAdding = true) }
        viewModelScope.launch {
            when (val added = repository.addMembers(chatId, picked)) {
                is Outcome.Success -> {
                    savedStateHandle[KEY_NOT_ADDED] = added.value.toLongArray()
                    finish(added.value)
                }

                is Outcome.Failure -> {
                    fail(added.error)
                }
            }
        }
    }

    /** Back to the chat's page, or first says whom of [notAdded] Telegram did not add. */
    private suspend fun finish(notAdded: List<Long>) {
        val dialog = notAddedDialog(chatId, notAdded, userRepository)
        if (dialog == null) close() else mutableState.update { it.copy(isAdding = false, notAdded = dialog) }
    }

    private fun fail(error: DomainError) {
        mutableState.update { it.copy(isAdding = false) }
        if (error is DomainError.FloodWait) {
            floodWaitJob?.cancel()
            floodWaitJob = viewModelScope.countDown(error.seconds, ::showFloodWait)
        } else if (error != DomainError.Silent) {
            effectChannel.trySend(CreateChatEffect.ShowError(error))
        }
    }

    private fun showFloodWait(wait: FloodWait?) {
        mutableState.update { it.copy(floodWait = wait) }
    }

    private fun shareLink(dialog: NotAddedDialog) {
        if (dialog.isSharing) return
        mutableState.update { it.copy(notAdded = dialog.copy(isSharing = true)) }
        viewModelScope.launch {
            when (val link = repository.inviteLink(chatId)) {
                is Outcome.Success -> {
                    effectChannel.send(CreateChatEffect.ShareLink(link.value))
                    close()
                }

                is Outcome.Failure -> {
                    mutableState.update { it.copy(notAdded = dialog.copy(isSharing = false)) }
                    fail(link.error)
                }
            }
        }
    }

    private fun close() {
        mutableState.update { it.copy(isAdding = false, notAdded = null) }
        savedStateHandle[KEY_NOT_ADDED] = null
        effectChannel.trySend(CreateChatEffect.OpenChat(chatId))
    }

    internal companion object {
        const val KEY_PREFIX = "addMembers"
        const val KEY_NOT_ADDED = "addMembers.notAdded"
    }
}
