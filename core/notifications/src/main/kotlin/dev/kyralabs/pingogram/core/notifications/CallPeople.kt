package dev.kyralabs.pingogram.core.notifications

import android.content.Context
import androidx.core.app.Person
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.ui.text.fullName
import dev.kyralabs.pingogram.core.ui.text.resolve
import kotlinx.coroutines.flow.first

/**
 * The people of one account's calls, as the call style's persons (`docs/adr/0031-multiple-accounts.md`): a caller or
 * a voice chat's chat, named and drawn from that account's [users], [chats] and [avatars].
 */
internal class CallPeople(
    private val context: Context,
    private val users: UserRepository,
    private val chats: ChatRepository,
    private val avatars: AvatarIcons,
) {
    /** The caller, asked of TDLib if not announced yet. */
    suspend fun user(userId: Long): User? = users.user(userId).first() ?: users.getUser(userId).getOrNull()

    suspend fun person(
        user: User?,
        userId: Long,
    ): Person {
        val name =
            user?.fullName()?.resolve(context.resources)?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notification_someone)
        return Person
            .Builder()
            .setName(name)
            .setIcon(avatars.icon(user?.profilePhoto, userId, name))
            .setImportant(true)
            .build()
    }

    /** A voice chat's chat: its title and photo. */
    suspend fun chatPerson(chatId: Long): Person {
        val chat = chats.chat(chatId).first()
        val name = chat?.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.call_notification_voice_chat)
        return Person
            .Builder()
            .setName(name)
            .setIcon(avatars.icon(chat?.photo, chatId, name))
            .setImportant(true)
            .build()
    }
}
