package dev.kyralabs.pingogram.feature.chat.ui.share

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.core.domain.model.WriteAccess
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.domain.repository.ShareRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.navigation.ShareRoute
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.forward.ChatTargets
import dev.kyralabs.pingogram.feature.chat.ui.forward.SendGate
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The share sheet ([ShareRoute], `REQUIREMENTS.md` FR-N2, direct share): what another app shared, or a `t.me/share`
 * link, held by [ShareInbox] under the route's id, and the chats it can go to ([ChatTargets]: Saved Messages first,
 * the chat list, search; only chats where the user can send messages). Nothing is ever sent without the user's tap
 * (Telegram's API terms).
 *
 * - **One chat picked**: [ShareEvent.Send] hands the share to that chat's conversation ([ShareInbox.deliver]), which
 *   puts the text into its composer, or the files into its attach preview with the text as their caption, for the
 *   user to send there; the sheet closes with [ShareClose.OpenChat].
 * - **A story** (from the stories viewer): [ShareEvent.Send] sends it to each chat picked, one or several, as
 *   several chats get a share, since it cannot wait in a composer. Secret chats are left out: a story cannot go there.
 * - **Several**: [ShareEvent.Send] sends the share to each, the comment first ([ShareRepository.share]), in
 *   [applicationScope], as the sheet and this view model go as it closes; what came of it goes to [results], whose
 *   snackbar the app shell shows.
 * - [closed] is null while the sheet shows; [ShareClose.Done] once dismissed or sent, and at once when the share is
 *   gone (taken by another sheet, or after process death, which ends the read grant of its files).
 *
 * The picked chats and the comment live in this view model, which survives configuration changes; after process death
 * there is nothing left to share, so nothing is restored.
 *
 * It takes the repositories the targets combine, plus the dispatcher, scope and inbox that tests replace, hence
 * `LongParameterList` is suppressed.
 */
@Suppress("LongParameterList")
@HiltViewModel
class ShareViewModel internal constructor(
    route: ShareRoute,
    private val inbox: ShareInbox,
    chats: ChatRepository,
    search: SearchRepository,
    users: UserRepository,
    groups: GroupRepository,
    private val shares: ShareRepository,
    dispatcher: CoroutineDispatcher,
    private val applicationScope: CoroutineScope,
    private val results: ShareResults,
    targetPreferences: TargetPreferences = TargetPreferences(),
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        inbox: ShareInbox,
        chats: ChatRepository,
        search: SearchRepository,
        users: UserRepository,
        groups: GroupRepository,
        shares: ShareRepository,
        @Dispatcher(Default) dispatcher: CoroutineDispatcher,
        @ApplicationScope applicationScope: CoroutineScope,
        results: ShareResults,
        targetPreferences: TargetPreferences,
    ) : this(
        savedStateHandle.toRoute<ShareRoute>(),
        inbox,
        chats,
        search,
        users,
        groups,
        shares,
        dispatcher,
        applicationScope,
        results,
        targetPreferences,
    )

    /** What is shared; null when the share was gone. */
    private val content: SharedContent? = inbox.take(route.shareId)?.takeUnless { it.isEmpty }

    private val closedState = MutableStateFlow<ShareClose?>(if (content == null) ShareClose.Done else null)

    /** How the sheet closed; null while it shows. */
    val closed: StateFlow<ShareClose?> = closedState.asStateFlow()

    /** The comment sent before the share to several chats, formatting included. */
    val comment = ComposerText()

    private val selected = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    private val chatTargets = ChatTargets(chats, search, users, groups, viewModelScope, preferences = targetPreferences)
    private val gate = SendGate(targetPreferences.slowMode, viewModelScope, comment)

    /** The sheet; null when there is nothing to share. */
    val sheet: StateFlow<ShareSheet?> =
        if (content == null) {
            MutableStateFlow(null)
        } else {
            val isStory = content.story != null
            val targets =
                chatTargets.targets { chat, access, _ ->
                    access == WriteAccess.Allowed && !(isStory && chat.type is ChatType.Secret)
                }
            combine(targets, selected, gate.state) { found, selected, gate ->
                ShareSheet(
                    text = ShareSummary.of(content.text.text),
                    fileCount = content.files.size,
                    fileKind = content.kind,
                    isStory = isStory,
                    isVoiceNote = content.voiceNote,
                    targets = found.targets,
                    selectedIds = selected,
                    isSearching = found.isSearching,
                    isLoading = found.isLoading,
                    searchError = found.error,
                    refusal = gate.refusal,
                    isCleared = gate.isCleared,
                    sendAnswers = gate.answers,
                )
            }.flowOn(dispatcher)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)
        }

    /** Handles what the user does in the sheet. */
    fun onEvent(event: ShareEvent) {
        if (closedState.value != null) return
        when (event) {
            is ShareEvent.QueryChanged -> {
                chatTargets.setQuery(event.query)
            }

            is ShareEvent.ToggleTarget -> {
                toggle(event.chatId)
            }

            ShareEvent.LoadMore -> {
                chatTargets.loadMore()
            }

            ShareEvent.CheckSend -> {
                checked { gate.setCleared() }
            }

            ShareEvent.Send -> {
                if (gate.state.value.isCleared) send() else checked(::send)
            }

            ShareEvent.Dismiss -> {
                gate.clear()
                closedState.value = ShareClose.Done
            }
        }
    }

    /** Picks or unpicks [chatId]; for a voice message to record, opens that chat at once. */
    private fun toggle(chatId: Long) {
        if (content?.voiceNote == true) {
            selected.value = persistentSetOf(chatId)
            send()
            return
        }
        gate.clear()
        selected.update { if (chatId in it) it.removing(chatId) else it.adding(chatId) }
    }

    /**
     * Runs [onPass] once no picked chat's slow mode refuses what would go at once: the comment, then the story, the
     * text or the files, an album being one message. One chat that only opens is not checked: nothing is sent yet.
     */
    private fun checked(onPass: () -> Unit) {
        val content = content ?: return
        val chatIds = selected.value.toList()
        if (chatIds.size == 1 && content.story == null) return onPass()
        val albums = (content.files.size + SharedContent.MAX_ALBUM - 1) / SharedContent.MAX_ALBUM
        val messages = albums.coerceAtLeast(1) + (if (comment.isBlank) 0 else 1)
        val shown = sheet.value?.targets.orEmpty()
        gate.check(chatIds, messages, { id -> shown.firstOrNull { it.chatId == id }?.title }, onPass)
    }

    /**
     * The one chat picked opens with the share; several get it, after the comment, as does any chat a story is shared
     * to. Nothing while none is picked.
     */
    private fun send() {
        val content = content ?: return
        val chatIds = selected.value.toList()
        when {
            chatIds.isEmpty() -> {
                return
            }

            chatIds.size == 1 && content.story == null -> {
                val chatId = chatIds.single()
                inbox.deliver(chatId, content)
                closedState.value = ShareClose.OpenChat(chatId)
            }

            else -> {
                val text = comment.content.takeUnless { it.text.isBlank() } ?: FormattedText.Empty
                closedState.value = ShareClose.Done
                applicationScope.launch { results.send(shares.share(chatIds, content, text)) }
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
