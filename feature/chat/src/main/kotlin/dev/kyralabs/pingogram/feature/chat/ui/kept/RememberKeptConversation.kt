package dev.kyralabs.pingogram.feature.chat.ui.kept

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.kyralabs.pingogram.feature.chat.ui.rememberConversationViewModelStoreOwner
import kotlinx.coroutines.flow.StateFlow

/**
 * What keeps the saved state of the one conversation this place shows, one for the surrounding view model store: the
 * Chats tab's for its pane, over the list and beside it, a conversation's for its tabs. Call it outside of what is
 * composed anew for each conversation, so that no earlier one's state stays behind.
 */
@Composable
internal fun rememberKeptConversation(
    kept: KeptConversationViewModel = hiltViewModel(key = "kept-conversation"),
): KeptConversationViewModel {
    val saveable = LocalSaveableStateRegistry.current
    DisposableEffect(kept, saveable) {
        // Saves nothing here: being asked tells a conversation that is covered from one the user leaves.
        val asked =
            saveable?.registerProvider(KEY_ASKED) {
                kept.onSaved()
                null
            }
        onDispose { asked?.unregister() }
    }
    val activity = LocalActivity.current as? LifecycleOwner
    DisposableEffect(kept, activity) {
        // It stays while a page covers the conversation; added again, it is there once.
        activity?.lifecycle?.addObserver(kept.activityEvents)
        onDispose {}
    }
    return kept
}

/**
 * [rememberKeptConversation] for the tabs of chat [chatId], whose tab in [selection] (a topic; null for all messages)
 * is the one kept, also while its tabs load and all messages show ([KeptTab]).
 */
@Composable
internal fun rememberKeptTab(
    chatId: Long,
    selection: StateFlow<Long?>,
): KeptConversationViewModel {
    val kept = rememberKeptConversation()
    val selected by selection.collectAsStateWithLifecycle()
    SideEffect { kept.show(tabPlace(chatId, selected)) }
    return kept
}

/** Shows [content] as chat [chatId]'s tab of topic [topicId] (null for all messages), its state kept by [kept]. */
@Composable
internal fun KeptTab(
    kept: KeptConversationViewModel,
    chatId: Long,
    topicId: Long?,
    content: @Composable () -> Unit,
) = CompositionLocalProvider(
    LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(kept, tabPlace(chatId, topicId)),
    content = content,
)

private fun tabPlace(
    chatId: Long,
    topicId: Long?,
) = ConversationPlace(chatId, spot = topicId?.toString().orEmpty())

private const val KEY_ASKED = "chat.keptConversation"
