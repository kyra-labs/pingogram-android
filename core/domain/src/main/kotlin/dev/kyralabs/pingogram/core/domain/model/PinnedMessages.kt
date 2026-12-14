package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList

/**
 * The pinned messages loaded for the page that lists them all: [messages] newest first, Telegram's count of the chat's
 * (or topic's) pinned messages ([totalCount], those not loaded yet too), and whether the oldest is among them
 * ([reachedOldest]), so that no older page is left to load.
 */
data class PinnedMessages(
    val messages: ImmutableList<Message>,
    val totalCount: Int,
    val reachedOldest: Boolean,
)
