package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Transcript
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.flow.Flow

/**
 * The transcripts of an account's voice and round video messages, and the speech language chosen for a chat's, kept on
 * this device only: never sent to Telegram or anywhere else. Logging out deletes them, as does the account leaving
 * the device.
 */
interface TranscriptRepository {
    /** The transcripts of chat [chatId]'s messages, by message id, then every change. */
    fun transcripts(chatId: Long): Flow<ImmutableMap<Long, Transcript>>

    /** Keeps [transcript] for message [messageId] of chat [chatId]; fails with `DomainError.Unknown` if it cannot. */
    suspend fun save(
        chatId: Long,
        messageId: Long,
        transcript: Transcript,
    ): Outcome<Unit>

    /** The speech language chosen for chat [chatId] (a BCP 47 tag; null without one), then every change. */
    fun language(chatId: Long): Flow<String?>

    /** Keeps [language] for chat [chatId]'s next transcripts; fails with `DomainError.Unknown` if it cannot. */
    suspend fun setLanguage(
        chatId: Long,
        language: String,
    ): Outcome<Unit>
}
