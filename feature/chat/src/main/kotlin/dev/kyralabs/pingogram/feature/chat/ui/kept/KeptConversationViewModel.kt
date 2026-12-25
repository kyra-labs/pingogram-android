package dev.kyralabs.pingogram.feature.chat.ui.kept

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.feature.chat.ui.SavedInBackground
import dev.kyralabs.pingogram.feature.chat.ui.attach.discardUnsentIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps the saved state of one conversation, the one its place on screen shows ([show]), so it is there again after
 * Android destroyed the activity, or after the app lock or a page covered it (`docs/PERFORMANCE.md` §3).
 *
 * What left is dropped, and the files it names deleted, once the place shows another conversation, where it no longer
 * holds ([LeftConversationCheck]), and as this view model is cleared while the app shows: the user signed out, or
 * switched to another account.
 */
@HiltViewModel
class KeptConversationViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val attachments: AttachmentRepository,
        private val leftCheck: LeftConversationCheck,
    ) : ViewModel() {
        /** Goes up once what came back turns out not to hold: the conversation on screen then starts afresh. */
        internal var generation by mutableIntStateOf(0)
            private set

        /** The conversations in the composition: two while one gives way to another. */
        private val composed = mutableListOf<KeptConversation>()

        private var left: LeftConversation? = savedState.get<Bundle>(KEY_LEFT)?.let(LeftConversation::of)

        /** The conversation the place shows, or is about to. */
        private var shown: ConversationPlace? = null

        /** Whether Android has this view model's own state, for the case that it destroys the activity. */
        private val background = SavedInBackground(savedState)

        private var activity: Lifecycle? = null
        private var isCleared = false

        /** The activity shows again, also while a page covers the conversation. */
        private val activityEvents =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> background.onStarted()
                    Lifecycle.Event.ON_DESTROY -> activity = null
                    else -> Unit
                }
            }

        init {
            savedState.setSavedStateProvider(KEY_LEFT) {
                val onScreen = composed.lastOrNull { it.place == shown }?.let { leftCheck.leaving(it, isAlive = true) }
                (onScreen ?: left)?.toBundle() ?: Bundle.EMPTY
            }
        }

        internal fun follow(activity: Lifecycle) {
            if (activity === this.activity) return
            this.activity?.removeObserver(activityEvents)
            this.activity = activity
            activity.addObserver(activityEvents)
        }

        /** The place shows the conversation at [place] from now on, or will once it can (a tab still loading). */
        internal fun show(place: ConversationPlace) {
            shown = place
            dropReplaced()
        }

        /** The saved state of the conversation at [place], with what it held where it is the one that left. */
        internal fun open(place: ConversationPlace): KeptConversation {
            val back = left?.takeIf { it.place == place && (it.isAlive || !leftCheck.isKnownOutdated(it)) }
            return KeptConversation(place, back)
        }

        internal fun onComposed(conversation: KeptConversation) {
            composed += conversation
            val back = conversation.cameFrom
            if (back != null && back === left) {
                left = null
                if (!back.isAlive) check(conversation, back)
            }
            dropReplaced()
        }

        /** The composition's state is being saved: what leaves it next may come back. */
        internal fun onSaved() = composed.forEach { it.mayComeBack = true }

        /** [conversation] left the composition, its view models living on where [isAlive]. */
        internal fun onDisposed(
            conversation: KeptConversation,
            isAlive: Boolean,
        ) {
            composed -= conversation
            conversation.check?.cancel()
            if (isCleared) return
            if (conversation.mayComeBack && conversation.place == shown) {
                left = leftCheck.leaving(conversation, isAlive)
                dropReplaced()
            } else if (conversation.mayComeBack || leftCheck.isLocked(conversation.place.chatId)) {
                // Its view models did not see the screen start again (behind the passcode there is none), and would
                // keep the files.
                attachments.discardUnsentIn(conversation.save())
            }
        }

        override fun onCleared() {
            isCleared = true
            activity?.removeObserver(activityEvents)
            if (!background.isSaved) drop()
        }

        private fun dropReplaced() {
            val left = left ?: return
            val shown = shown ?: return
            if (left.place != shown || composed.any { it.place == shown }) drop()
        }

        private fun drop() {
            left?.let { attachments.discardUnsentIn(it.state) }
            left = null
        }

        /** Starts [conversation] afresh if [back], what it came back with, turns out not to hold. */
        private fun check(
            conversation: KeptConversation,
            back: LeftConversation,
        ) {
            conversation.check =
                viewModelScope.launch {
                    if (!leftCheck.isOutdated(back)) return@launch
                    attachments.discardUnsentIn(back.state)
                    generation++
                }
        }

        private companion object {
            const val KEY_LEFT = "keptConversation"
        }
    }
