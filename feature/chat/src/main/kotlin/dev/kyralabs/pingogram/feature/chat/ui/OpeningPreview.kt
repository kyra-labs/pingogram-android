package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * The newest messages TDLib has on the device, shown while the server is asked for those the conversation of chat
 * [chatId] opens at (the unread divider, or where the user left it), for [ChatWindow], whose [state] it shares.
 *
 * - They show [SHOWN_AFTER] into the wait, at the list's end, with the older pages' indicator above them, or its error
 *   with "Try again" if the request fails. Nothing on screen counts as read meanwhile ([WindowState.countsAsRead]), as
 *   reading the newest message reads all before it, and the place where the user left the chat stays as it was.
 * - The answer takes an untouched list to where the conversation opens, in one step.
 * - Once the user has touched the list or begins to write ([onTouched]), it stays, and the messages up to that place
 *   load as older pages.
 *
 * [show] puts the list at the end of the history as it is now.
 */
internal class OpeningPreview(
    private val chatId: Long,
    private val repository: MessageRepository,
    private val state: MutableStateFlow<WindowState>,
    private val show: suspend () -> Unit,
) {
    /** Runs [load] for the messages at [target], with the newest ones on screen while it takes long. */
    suspend fun during(
        target: AnchorTarget,
        load: suspend () -> Outcome<Unit>,
    ): Outcome<Unit> =
        coroutineScope {
            val showing =
                launch {
                    if (!target.isPlace || state.value.shown != null) return@launch
                    delay(SHOWN_AFTER)
                    if (repository.previewNewest(chatId)) show()
                }
            try {
                load()
            } finally {
                showing.cancel()
            }
        }

    /**
     * The user reads the messages on screen, or writes: the answer no longer moves the list, unless it has just come.
     * After a failure there is none to come.
     */
    fun onTouched() {
        val now = state.value
        if (now.preview != Preview.Untouched) return
        if (now.openError != null || repository.keepPreview(chatId)) {
            state.update { it.copy(preview = Preview.Kept) }
        }
    }

    /** Follows the user's writing in [text], which counts as a touch, in [scope]. */
    fun followWriting(
        text: ComposerText,
        scope: CoroutineScope,
    ) {
        snapshotFlow { text.userEdits }.drop(1).onEach { onTouched() }.launchIn(scope)
    }

    /** The server has answered and the messages on screen stay; returns the history. */
    suspend fun onAnswered(): ChatHistory {
        val history = repository.history(chatId).first()
        state.update { it.copy(preview = Preview.Answered, openError = null, readFrom = history.loadId) }
        return history
    }

    companion object {
        /** How long the server may take before the newest messages on the device show. */
        val SHOWN_AFTER = 2.seconds
    }
}

/**
 * Whether the messages on screen only stand in for those the conversation opens at ([OpeningPreview]).
 *
 * @property isWaiting the server has not answered yet.
 */
internal enum class Preview(
    val isWaiting: Boolean,
) {
    /** They are those the conversation opened at, or jumped to. */
    None(isWaiting = false),

    /** They stand in, and the answer replaces them. */
    Untouched(isWaiting = true),

    /** They stand in, and stay. */
    Kept(isWaiting = true),

    /** They stayed as the server answered: the older pages lead to where the conversation would have opened. */
    Answered(isWaiting = false),
}

/** A place in the chat that the list goes to by itself: not a message the user looks for, nor the end or the start. */
private val AnchorTarget.isPlace: Boolean
    get() = this is AnchorTarget.Unread || (this is AnchorTarget.Message && !highlight)

/**
 * Whether [history] goes back to the messages read before [unreadAfterId], or to the chat's start, so its first unread
 * message is the chat's: those that stand in, or stayed ([OpeningPreview]), can begin after it.
 */
internal fun WindowState.reachesUnread(
    unreadAfterId: Long,
    history: ChatHistory,
): Boolean {
    val oldestId = history.messages.lastOrNull()?.id ?: Long.MIN_VALUE
    return preview == Preview.None || history.reachedStart || oldestId <= unreadAfterId
}
