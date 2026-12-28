package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import kotlinx.coroutines.flow.Flow

/**
 * Where a message's actions open (Settings → Chats → "Message menu", `REQUIREMENTS.md` FR-C6). Kept on this device,
 * next to the message by default.
 */
interface MessageMenuSettingsRepository {
    /** The user's choice, then every change. Never fails: unreadable settings read as next to the message. */
    val style: Flow<MessageMenuStyle>

    /** Saves it; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setStyle(style: MessageMenuStyle): Outcome<Unit>
}
