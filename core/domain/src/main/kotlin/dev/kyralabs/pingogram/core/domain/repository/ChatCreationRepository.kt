package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.CreatedGroup
import dev.kyralabs.pingogram.core.domain.model.MessageAutoDelete
import dev.kyralabs.pingogram.core.domain.model.UsernameCheck
import kotlinx.collections.immutable.ImmutableList

/**
 * Creating groups and channels (`REQUIREMENTS.md` FR-P4): the chat itself with its photo, a channel's public username
 * or invite link, and the people the user picked to add. Every request is one the user asked for, one chat at a time,
 * adding only whom they picked (Telegram's API terms: nothing automated).
 *
 * Failures are `DomainError.Network` (no answer in time), `DomainError.FloodWait`, `DomainError.TooManyChats`,
 * `DomainError.AccountRestricted`, `DomainError.TitleInvalid` and others as TDLib reports them.
 */
interface ChatCreationRepository {
    /**
     * Creates a group named [title] with the users [userIds] (the user's picks, at most
     * `ChatCreationLimits.MEMBERS_TO_ADD_MAX`), whose messages are deleted after [autoDelete]: a basic group, or a
     * supergroup when no one or more people than a basic group holds are added
     * (`ChatCreationLimits.BASIC_GROUP_SIZE_MAX`).
     * With [photoPath] (from `PickedPhotoRepository.preparePhoto`) the group gets that photo once created; uploading
     * it carries on after this returns, and the copy is deleted then. A failure keeps the copy, for another attempt or
     * `PickedPhotoRepository.discardPhoto`.
     */
    suspend fun createGroup(
        title: String,
        userIds: List<Long>,
        autoDelete: MessageAutoDelete,
        photoPath: String?,
    ): Outcome<CreatedGroup>

    /**
     * Creates a channel named [title] with [description] (may be empty), private until it gets a username
     * ([setUsername]): its chat id. [photoPath] as for [createGroup].
     */
    suspend fun createChannel(
        title: String,
        description: String,
        photoPath: String?,
    ): Outcome<Long>

    /** Whether channel [chatId] could take [username] (without `@`), asking Telegram. */
    suspend fun checkUsername(
        chatId: Long,
        username: String,
    ): Outcome<UsernameCheck>

    /** Makes channel [chatId] public under [username] (without `@`). */
    suspend fun setUsername(
        chatId: Long,
        username: String,
    ): Outcome<Unit>

    /** The primary invite link of group or channel [chatId], created if it has none yet. */
    suspend fun inviteLink(chatId: Long): Outcome<String>

    /**
     * Adds the users [userIds] to group or channel [chatId]: the ids of those Telegram did not add, usually for their
     * privacy settings. A failure (a wait, the network, the user's rights, a full group) may come after some were
     * added.
     */
    suspend fun addMembers(
        chatId: Long,
        userIds: List<Long>,
    ): Outcome<ImmutableList<Long>>
}
