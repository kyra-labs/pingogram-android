package dev.kyralabs.pingogram.feature.chat.ui.transcription

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.Transcript
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * What the user chose to see of a chat's transcripts, by message: whose text shows, whose automatic one is hidden, and
 * the long ones shown whole. Kept in [savedState], so it survives process death.
 */
internal class TranscriptChoices(
    private val savedState: SavedStateHandle,
) {
    val state: Flow<State> =
        combine(
            savedState.getStateFlow(KEY_SHOWN, LongArray(0)),
            savedState.getStateFlow(KEY_HIDDEN, LongArray(0)),
            savedState.getStateFlow(KEY_EXPANDED, LongArray(0)),
        ) { shown, hidden, expanded -> State(shown.toSet(), hidden.toSet(), expanded.toSet()) }

    fun show(messageId: Long) {
        change(KEY_SHOWN) { it + messageId }
        change(KEY_HIDDEN) { it - messageId }
    }

    fun hide(messageId: Long) {
        change(KEY_SHOWN) { it - messageId }
        change(KEY_HIDDEN) { it + messageId }
        change(KEY_EXPANDED) { it - messageId }
    }

    fun showWhole(messageId: Long) = change(KEY_EXPANDED) { it + messageId }

    /** As if message [messageId] had never been asked for. */
    fun forget(messageId: Long) = change(KEY_SHOWN) { it - messageId }

    private fun change(
        key: String,
        change: (Set<Long>) -> Set<Long>,
    ) {
        savedState[key] = change(savedState.get<LongArray>(key).orEmpty()).toLongArray()
    }

    private fun LongArray?.orEmpty(): Set<Long> = this?.toSet().orEmpty()

    data class State(
        val shown: Set<Long>,
        val hidden: Set<Long>,
        val expanded: Set<Long>,
    ) {
        /** Whether message [messageId]'s [transcript] shows: asked for, or automatic and not hidden. */
        fun shows(
            messageId: Long,
            transcript: Transcript,
        ): Boolean = messageId in shown || (transcript.isAutomatic && messageId !in hidden)
    }

    private companion object {
        const val KEY_SHOWN = "transcription.shown"
        const val KEY_HIDDEN = "transcription.hidden"
        const val KEY_EXPANDED = "transcription.expanded"
    }
}
