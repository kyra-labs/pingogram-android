package dev.kyralabs.pingogram.core.domain.model

/**
 * Which chats a search of chats finds (`SearchRepository.searchChats` and `searchPublicChats`), as search's tabs
 * choose.
 */
enum class ChatSearchFilter {
    /** Chats of every kind. */
    All,

    /** Channels only. */
    Channels,

    /** Bots only, with a Mini App or without. */
    Bots,
}
