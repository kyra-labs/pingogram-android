package dev.kyralabs.pingogram.feature.chat.ui.forward

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import dev.kyralabs.pingogram.core.domain.model.SlowModeRefusal
import dev.kyralabs.pingogram.core.domain.usecase.CheckSlowMode
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.durationUiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.time.DurationUnit

/**
 * The check a sheet that sends to several chats makes when Send is tapped (`REQUIREMENTS.md` FR-C6): while a picked
 * chat's slow mode would refuse what goes ([CheckSlowMode]), nothing is sent to anyone and the sheet says which chat
 * and why. What it found goes away when the picks or [comment] change ([clear]).
 */
internal class SendGate(
    private val check: CheckSlowMode?,
    private val scope: CoroutineScope,
    private val comment: ComposerText,
) {
    /**
     * What the last check found: [refusal] to show, or [isCleared] for the sheet to close and send. [answers] counts
     * them, so the same answer to a second tap is still felt and announced.
     */
    @Immutable
    data class State(
        val refusal: UiText? = null,
        val isCleared: Boolean = false,
        val answers: Int = 0,
    )

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()
    private var checking: Job? = null

    /** The comment the last check was asked for: only another one takes back what it found. */
    private var checkedComment: String? = null

    init {
        scope.launch { snapshotFlow { comment.state.text.toString() }.collect { if (it != checkedComment) clear() } }
    }

    /**
     * Runs [onPass] once no chat of [chatIds] refuses [messages] messages (an album is one); else shows why, naming
     * the chat with [titleOf]. One check at a time.
     */
    fun check(
        chatIds: List<Long>,
        messages: Int,
        titleOf: (Long) -> UiText?,
        onPass: () -> Unit,
    ) {
        if (checking?.isActive == true) return
        checkedComment = comment.state.text.toString()
        checking =
            scope.launch {
                val refusals = check?.refusals(chatIds, messages).orEmpty()
                if (refusals.isEmpty()) onPass() else answer(State(refusal = refusals.text(titleOf)))
            }
    }

    /** The check passed for a sheet that closes before it sends. */
    fun setCleared() {
        answer(State(isCleared = true))
    }

    private fun answer(state: State) {
        mutableState.value = state.copy(answers = mutableState.value.answers + 1)
    }

    /** The picks or the comment changed, or the sheet closed: what was found no longer holds. */
    fun clear() {
        checking?.cancel()
        mutableState.value = State(answers = mutableState.value.answers)
    }
}

/** One chat by its name and why; several, or one whose name is not at hand, by their number. */
private fun List<SlowModeRefusal>.text(titleOf: (Long) -> UiText?): UiText {
    val one = singleOrNull()
    val title = one?.let { titleOf(it.chatId) }
    return when {
        one == null || title == null -> {
            UiText.plural(R.plurals.forward_slow_mode_chats, size, size)
        }

        one is SlowModeRefusal.Waiting -> {
            // Rounded up, so it never claims less time than is left.
            val seconds = ceil(one.left.toDouble(DurationUnit.SECONDS)).toLong().coerceAtLeast(1)
            UiText.resource(R.string.forward_slow_mode_wait, title, durationUiText(seconds))
        }

        else -> {
            UiText.resource(R.string.forward_slow_mode_one, title)
        }
    }
}
