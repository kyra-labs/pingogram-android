package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList

/** A page of chats a search found, from `SearchRepository.popularApps`. */
data class FoundChats(
    /** In the order found; never the same chat twice. */
    val chats: ImmutableList<Chat>,
    /** What to pass to the next call for the page after this one; null once there is nothing more to find. */
    val nextOffset: String?,
)
