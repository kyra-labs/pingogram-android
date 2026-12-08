package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Immutable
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
    val known = listOfNotNull(chat.userId, myUserId).mapNotNull { id -> users.knownUser(id) }
    val people = ChatPeople(known.associateBy { it.id }, myUserId, chats = emptyMap())
    return known(chat, groups.knownGroupOf(chat), people)
}
