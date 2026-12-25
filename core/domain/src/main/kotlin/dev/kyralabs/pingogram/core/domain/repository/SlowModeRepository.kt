package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.domain.model.SlowMode
import kotlinx.coroutines.flow.Flow

/**
 * The slow mode of a conversation (`docs/TDLIB.md` "Slow mode"): how often a member may write, and when the user may
 * send again. Telegram counts the wait and starts it when a message of the user's arrives; nothing is calculated
 * here, and nothing lets a message through before its time.
 */
interface SlowModeRepository {
    /**
     * The slow mode of chat [chatId] as it applies to the user, null where there is none: any chat but a group with
     * slow mode on, and such a group for its owner, an administrator or a member whose boosts lift the limit. A
     * promotion, a demotion and a boost are followed. Asked when collection starts, on [refresh], whenever TDLib
     * reports the group changed, and once more when the wait ends; never on a timer. A request that fails keeps
     * the last value.
     */
    fun slowMode(chatId: Long): Flow<SlowMode?>

    /**
     * Asks again for chat [chatId], for those collecting [slowMode]: the app came back to the foreground, where the
     * time left may have changed without a word from TDLib.
     */
    fun refresh(chatId: Long)
}
