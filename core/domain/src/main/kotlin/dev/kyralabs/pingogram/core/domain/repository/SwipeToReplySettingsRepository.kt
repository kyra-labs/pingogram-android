package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import kotlinx.coroutines.flow.Flow

/**
 * Which way a message is swiped to reply to it (Settings → Chats → "Swipe to reply", `REQUIREMENTS.md` FR-X33). Kept on
 * this device, toward the end by default.
 */
interface SwipeToReplySettingsRepository {
    /** The user's choice, then every change. Never fails: unreadable settings read as toward the end. */
    val direction: Flow<SwipeToReplyDirection>

    /** Saves it; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setDirection(direction: SwipeToReplyDirection): Outcome<Unit>
}
