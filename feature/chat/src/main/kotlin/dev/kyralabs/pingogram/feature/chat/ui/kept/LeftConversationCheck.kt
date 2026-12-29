package dev.kyralabs.pingogram.feature.chat.ui.kept

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatPlaces
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import javax.inject.Inject

/**
 * Whether a conversation that left may come back as it was: not where the user is signed in to another account by then,
 * nor where its chat is locked, left or deleted.
 */
class LeftConversationCheck internal constructor(
    private val chats: ChatRepository,
    private val chatLocks: ChatLockRepository,
    private val users: UserRepository,
    /** The slot of the account the screens showed when this was made, whose the repositories are. */
    private val account: Int,
) {
    @Inject
    constructor(
        chats: ChatRepository,
        chatLocks: ChatLockRepository,
        users: UserRepository,
        graphs: AccountGraphs,
        demo: DemoRepository,
    ) : this(
        chats,
        chatLocks,
        users,
        account = if (demo.isDemo.value) ChatPlaces.DEMO_ACCOUNT else graphs.activeSlot.value,
    )

    /** [conversation] as it leaves, its view models living on where [isAlive]. */
    internal fun leaving(
        conversation: KeptConversation,
        isAlive: Boolean,
    ) = LeftConversation(
        place = conversation.place,
        account = account,
        // Leaving again before TDLib said who and what, it is as it came.
        userId = users.myUserId.value ?: conversation.cameFrom?.userId,
        wasListed =
            chats.knownChat(conversation.place.chatId)?.lists?.isNotEmpty()
                ?: (conversation.cameFrom?.wasListed == true),
        saved = if (isAlive) null else conversation.save(),
        alive = conversation.takeIf { isAlive },
    )

    /** Whether chat [chatId] is behind the passcode now. */
    internal fun isLocked(chatId: Long) = chatId in chatLocks.hiddenChatIds.value.orEmpty()

    /** Whether [left] is known not to hold, without waiting. */
    internal fun isKnownOutdated(left: LeftConversation) = isOfAnotherUser(left) || isLocked(left.place.chatId)

    /** Whether [left] does not hold, once the settings are read and TDLib has answered. */
    internal suspend fun isOutdated(left: LeftConversation): Boolean =
        merge(
            flow {
                users.myUserId.filterNotNull().first()
                emit(isOfAnotherUser(left))
            },
            flow { emit(left.place.chatId in chatLocks.hiddenChatIds.filterNotNull().first()) },
            flow { emit(isGone(left)) },
        ).firstOrNull { it } == true

    private fun isOfAnotherUser(left: LeftConversation): Boolean {
        val user = users.myUserId.value
        return account != left.account || (user != null && left.userId != null && user != left.userId)
    }

    /** Whether the user left or deleted the chat: TDLib does not know it, or it is in no chat list any more. */
    private suspend fun isGone(left: LeftConversation): Boolean {
        val id = left.place.chatId
        return when (val chat = chats.getChat(id)) {
            is Outcome.Failure -> chat.error == DomainError.NotFound
            is Outcome.Success -> left.wasListed && chat.value.lists.isEmpty() && isInNoList(id)
        }
    }

    /** TDLib announces a chat right before its lists: by its answer to a request, both are here. */
    private suspend fun isInNoList(chatId: Long): Boolean {
        chats.abilities(chatId)
        return chats
            .knownChat(chatId)
            ?.lists
            .orEmpty()
            .isEmpty()
    }
}
