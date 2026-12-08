package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalInspectionMode
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState

/**
 * The conversation's top bar and composer as memory knows its chat when the conversation opens
 * ([ChatStateMapper.known]): what shows before [ChatViewModel.uiState]'s first value, so the top bar is there from the
 * first frame instead of popping in with the messages.
 */
@Immutable
internal data class KnownConversation(
    val header: ChatHeader,
    val composer: ComposerUiState,
)

/** The chat's name on this phone ([name], `REQUIREMENTS.md` FR-X20) in the title, as [withLocalName] for the state. */
internal fun KnownConversation.withLocalName(name: String?): KnownConversation =
    if (name == null) this else copy(header = header.copy(title = UiText.Plain(name)))

/**
 * The top bar and composer of the chat [chatId] as [chats], [users] and [groups] hold it in memory now, read without
 * waiting ([ChatStateMapper.known]): the top bar from the conversation's first frame. Null for a chat TDLib has not
 * announced yet.
 */
internal fun ChatStateMapper.knownConversation(
    chatId: Long,
    chats: ChatRepository,
    users: UserRepository,
    groups: GroupRepository,
): KnownConversation? {
    val chat = chats.knownChat(chatId) ?: return null
    val myUserId = users.myUserId.value
    val knownUsers = listOfNotNull(chat.userId, myUserId).mapNotNull { id -> users.knownUser(id) }
    val people = ChatPeople(knownUsers.associateBy { it.id }, myUserId, chats = emptyMap())
    return known(chat, groups.knownGroupOf(chat), people)
}

/**
 * The composer the bottom bar shows: [state]'s, or until its first value the one memory [known]; nothing in the
 * screen's first frame, which lays out the top bar, so the composer is laid out in the next frame, on its own.
 */
@Composable
internal fun shownComposer(
    state: ChatUiState,
    known: KnownConversation?,
): ComposerUiState {
    // A static preview draws one frame: the composer is in it there.
    val inspecting = LocalInspectionMode.current
    var afterFirstFrame by remember { mutableStateOf(inspecting) }
    if (!afterFirstFrame) LaunchedEffect(Unit) { withFrameNanos { afterFirstFrame = true } }
    val stateArrived = state.header != null || state.content != ChatContent.Loading
    return when {
        !afterFirstFrame -> ComposerUiState.Hidden
        stateArrived -> state.composer
        else -> known?.composer ?: state.composer
    }
}
