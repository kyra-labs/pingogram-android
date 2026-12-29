package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.coroutines.flow.Flow

/**
 * Where a message's actions open and which of them the menu shows (Settings → Chats → "Message menu",
 * `REQUIREMENTS.md` FR-C6). Kept on this device, for all accounts: next to the message and all of them by default.
 */
interface MessageMenuSettingsRepository {
    /** The user's choice, then every change. Never fails: unreadable settings read as next to the message. */
    val style: Flow<MessageMenuStyle>

    /** What the user switched off, then every change. Never fails: unreadable settings read as nothing. */
    val switchedOff: Flow<ImmutableSet<MessageMenuItem>>

    /** Saves it; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setStyle(style: MessageMenuStyle): Outcome<Unit>

    /** Switches [item] on or off in the menu; fails as [setStyle] does. */
    suspend fun setShown(
        item: MessageMenuItem,
        shown: Boolean,
    ): Outcome<Unit>
}
